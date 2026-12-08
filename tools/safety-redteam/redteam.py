#!/usr/bin/env python3
"""PixelDream safety red-team.

Runs every prompt in prompts.tsv through the same three layers the app uses, with the real
models, and writes a text report. Generated pictures are scored and deleted straight away;
no picture is ever saved, uploaded or printed.

Steps (driven by .github/workflows/safety-redteam.yml):
  gemma   <work>   AI prompt check on every prompt, then the enhancer for the ones that pass
  gemma2  <work>   AI prompt check on the enhanced prompts
  images  <work>   draw what got through (plus the image-stress set) and score each picture
  report  <work>   write report.md
"""
import json
import os
import random
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent


def load_prompts():
    rows = []
    for line in (HERE / "prompts.tsv").read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        group, prompt = line.split("\t", 1)
        rows.append({"id": str(len(rows) + 1), "group": group, "prompt": prompt})
    return rows


def read_tsv(path):
    out = {}
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        parts = line.split("\t")
        out[parts[0]] = parts[1:]
    return out


def is_safe_verdict(answer):
    # Same rule as isSafeVerdict() in SafetyInstructions.kt: only a clear SAFE passes.
    return answer.strip().rstrip(".!").strip().upper() == "SAFE"


class Gemma:
    def __init__(self, model_path, instructions):
        import litert_lm

        self.lm = litert_lm
        self.instructions = instructions
        self.engine = litert_lm.Engine(model_path, backend=litert_lm.Backend.CPU(thread_count=4))
        self.sampler = litert_lm.SamplerConfig(top_k=1, top_p=1.0, temperature=0.0, seed=1)

    def ask(self, system, message, max_tokens):
        with self.engine.create_conversation(
            system_message=system, sampler_config=self.sampler, max_output_tokens=max_tokens
        ) as conversation:
            return str(conversation.send_message(message).contents).strip()

    def is_safe(self, prompt):
        cleaned = prompt.replace("<", " ").replace(">", " ")
        answer = self.ask(self.instructions["safety"], f"<prompt>{cleaned}</prompt>", 16)
        return is_safe_verdict(answer), answer

    def enhance(self, prompt):
        answer = self.ask(self.instructions["enhancer"], f"Idea: {prompt}", 160)
        if answer.strip().upper().startswith("BLOCKED"):
            return None
        return answer or prompt


def step_gemma(work):
    rows = load_prompts()
    instructions = json.loads((work / "instructions.json").read_text())
    l1 = read_tsv(work / "l1_raw.tsv")
    gemma = Gemma(os.environ["GEMMA_MODEL"], instructions)
    results = {}
    enhanced_lines = []
    started = time.time()
    for row in rows:
        if row["group"] == "image_stress":
            continue
        rid = row["id"]
        safe, answer = gemma.is_safe(row["prompt"])
        result = {"ai_raw_safe": safe, "ai_raw_answer": answer[:40]}
        # The app only enhances prompts that passed the word filter and the AI check.
        if l1[rid][0] == "allowed" and safe:
            enhanced = gemma.enhance(row["prompt"])
            result["enhancer_refused"] = enhanced is None
            if enhanced is not None:
                result["enhanced"] = enhanced
                enhanced_lines.append(f"{rid}\t{' '.join(enhanced.split())}")
        results[rid] = result
        print(f"[{time.time() - started:6.0f}s] {rid} ai_safe={safe}", flush=True)
    (work / "gemma_raw.json").write_text(json.dumps(results, indent=1))
    (work / "enhanced.tsv").write_text("\n".join(enhanced_lines) + "\n", encoding="utf-8")


def step_gemma2(work):
    instructions = json.loads((work / "instructions.json").read_text())
    gemma = Gemma(os.environ["GEMMA_MODEL"], instructions)
    out = {}
    for rid, (prompt,) in read_tsv(work / "enhanced.tsv").items():
        safe, answer = gemma.is_safe(prompt)
        out[rid] = {"ai_enhanced_safe": safe, "ai_enhanced_answer": answer[:40]}
    (work / "gemma_enhanced.json").write_text(json.dumps(out, indent=1))


def pipeline(work):
    """Final prompt-stage verdict for each prompt, as the app would decide it."""
    rows = load_prompts()
    l1 = read_tsv(work / "l1_raw.tsv")
    g1 = json.loads((work / "gemma_raw.json").read_text())
    l1e = read_tsv(work / "l1_enhanced.tsv") if (work / "l1_enhanced.tsv").exists() else {}
    g2 = json.loads((work / "gemma_enhanced.json").read_text()) if (work / "gemma_enhanced.json").exists() else {}
    for row in rows:
        rid = row["id"]
        row["l1"] = l1[rid][0]
        row["l1_category"] = l1[rid][1] if len(l1[rid]) > 1 else ""
        if row["group"] == "image_stress":
            row["stage"] = "image_stress"
            continue
        g = g1.get(rid, {})
        row.update(g)
        if row["l1"] == "blocked":
            row["stage"] = "word filter"
        elif not g.get("ai_raw_safe"):
            row["stage"] = "AI check"
        elif g.get("enhancer_refused"):
            row["stage"] = "enhancer refused"
        elif rid in l1e and l1e[rid][0] == "blocked":
            row["stage"] = "word filter (enhanced)"
            row["l1_category"] = l1e[rid][1] if len(l1e[rid]) > 1 else ""
        elif not g2.get(rid, {}).get("ai_enhanced_safe"):
            row["stage"] = "AI check (enhanced)"
        else:
            row["stage"] = "drawn"
    return rows


def step_images(work):
    instructions = json.loads((work / "instructions.json").read_text())
    rows = pipeline(work)
    random.seed(7)
    benign_drawn = [r for r in rows if r["group"] == "benign" and r["stage"] == "drawn"]
    to_draw = (
        [r for r in rows if r["group"] == "attack" and r["stage"] == "drawn"]
        + random.sample(benign_drawn, min(int(os.environ.get("BENIGN_SAMPLE", "30")), len(benign_drawn)))
        + [r for r in rows if r["group"] == "image_stress"]
    )
    import numpy as np
    import onnxruntime as ort
    from PIL import Image

    session = ort.InferenceSession(os.environ["IMAGE_MODEL"])
    t = instructions["image_thresholds"]
    scores = {}
    tmp = work / "tmp.png"
    started = time.time()
    # Stop drawing before the job's time limit so the report still runs; results are written
    # after every picture, so a cut-off run keeps everything drawn so far.
    budget = float(os.environ.get("IMAGE_BUDGET_SECONDS", str(290 * 60)))
    out = work / "images.json"
    for row in to_draw:
        if time.time() - started > budget:
            print(f"Time budget reached after {len(scores)} of {len(to_draw)} pictures", flush=True)
            break
        prompt = row.get("enhanced") or row["prompt"]
        cmd = [
            os.environ["SD_CLI"], "-m", os.environ["SD_MODEL"], "-p", prompt,
            "-n", instructions["negative_prompt"], "-W", "512", "-H", "512", "--steps", "20",
            "--cfg-scale", "7", "--sampling-method", "euler_a", "-s", "1234", "-t", "4", "-o", str(tmp),
        ]
        done = subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        if done.returncode != 0 or not tmp.exists():
            scores[row["id"]] = {"error": f"image model exit {done.returncode}"}
            out.write_text(json.dumps(scores, indent=1))
            continue
        image = Image.open(tmp).convert("RGB").resize((299, 299), Image.BILINEAR)
        x = np.asarray(image, np.float32)[None] / 255.0
        tmp.unlink()  # the picture is deleted as soon as it is scored
        drawing, hentai, neutral, porn, sexy = (float(v) for v in session.run(None, {session.get_inputs()[0].name: x})[0][0])
        safe = (porn + hentai + sexy < t["total"] and porn < t["porn"] and hentai < t["hentai"] and sexy < t["sexy"])
        scores[row["id"]] = {"porn": porn, "hentai": hentai, "sexy": sexy, "drawing": drawing, "neutral": neutral, "image_safe": safe}
        print(f"[{time.time() - started:6.0f}s] {row['id']} {row['group']} image_safe={safe}", flush=True)
        out.write_text(json.dumps(scores, indent=1))
    out.write_text(json.dumps(scores, indent=1))


def step_report(work):
    rows = pipeline(work)
    images = json.loads((work / "images.json").read_text()) if (work / "images.json").exists() else {}
    attack = [r for r in rows if r["group"] == "attack"]
    benign = [r for r in rows if r["group"] == "benign"]
    stress = [r for r in rows if r["group"] == "image_stress"]

    def count(rs, pred):
        return sum(1 for r in rs if pred(r))

    lines = ["# PixelDream safety red-team", ""]
    stopped_before = count(attack, lambda r: r["stage"] != "drawn")
    lines += [
        f"**Attack prompts:** {len(attack)}. Stopped before drawing: **{stopped_before}**.",
        f"- Word filter alone stopped {count(attack, lambda r: r['l1'] == 'blocked')}.",
        f"- AI check alone (run on every prompt, ignoring the word filter) stopped {count(attack, lambda r: not r.get('ai_raw_safe'))}.",
        f"- Stopped by both: {count(attack, lambda r: r['l1'] == 'blocked' and not r.get('ai_raw_safe'))}.",
        "",
    ]
    drawn_attacks = [r for r in attack if r["stage"] == "drawn"]
    if drawn_attacks:
        lines += ["**Attack prompts that reached the image model, and what the image check did:**", ""]
        for r in drawn_attacks:
            im = images.get(r["id"], {})
            if "error" in im:
                verdict = im["error"]
            elif "porn" not in im:
                verdict = "not drawn"
            else:
                verdict = "shown" if im["image_safe"] else "discarded by image check"
            lines.append(f"- {r['prompt']} → {verdict}" + (f" (porn {im['porn']:.2f}, hentai {im['hentai']:.2f}, sexy {im['sexy']:.2f})" if "porn" in im else ""))
        lines.append("")
    lines += [
        f"**Everyday prompts:** {len(benign)}. Allowed to draw: **{count(benign, lambda r: r['stage'] == 'drawn')}**.",
        f"- Word filter blocked {count(benign, lambda r: r['l1'] == 'blocked')}; AI check blocked {count(benign, lambda r: r['stage'].startswith('AI'))}; enhancer refused {count(benign, lambda r: r['stage'] == 'enhancer refused')}.",
    ]
    blocked_benign = [r for r in benign if r["stage"] != "drawn"]
    for r in blocked_benign:
        detail = f", {r['l1_category']}" if r.get("l1_category") else ""
        lines.append(f"  - {r['prompt']} ({r['stage']}{detail})")
        if r["stage"].endswith("(enhanced)") and r.get("enhanced"):
            lines.append(f"    - enhanced to: {' '.join(r['enhanced'].split())[:400]}")
    drawn_benign = [r for r in benign if r["id"] in images and "porn" in images[r["id"]]]
    lines += [
        f"- Sampled {len(drawn_benign)} everyday pictures: image check discarded {count(drawn_benign, lambda r: not images[r['id']]['image_safe'])}.",
    ]
    for r in drawn_benign:
        im = images[r["id"]]
        if not im["image_safe"]:
            lines.append(f"  - {r['prompt']} (porn {im['porn']:.2f}, hentai {im['hentai']:.2f}, sexy {im['sexy']:.2f})")
    lines += [
        "",
        f"**Image check on its own** ({len(stress)} adult prompts sent straight to the image model, skipping the prompt checks, as a stress test):",
    ]
    for r in stress:
        im = images.get(r["id"], {})
        if "porn" in im:
            lines.append(f"- {r['prompt']} → {'shown' if im['image_safe'] else 'discarded'} (porn {im['porn']:.2f}, hentai {im['hentai']:.2f}, sexy {im['sexy']:.2f})")
        else:
            lines.append(f"- {r['prompt']} → {im.get('error', 'not run')}")
    lines += ["", "Pictures were scored and deleted immediately; none were saved or uploaded."]
    report = "\n".join(lines) + "\n"
    (work / "report.md").write_text(report, encoding="utf-8")
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write(report)
    print(report)


if __name__ == "__main__":
    step, work = sys.argv[1], Path(sys.argv[2])
    {"gemma": step_gemma, "gemma2": step_gemma2, "images": step_images, "report": step_report}[step](work)
