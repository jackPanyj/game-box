#!/usr/bin/env python3
"""Offline TTS generator for tvenglish (Kokoro, Apache-2.0).

Reads ../assets/tvenglish/content.txt and writes
  en/<id>.ogg   English word / phrase  (say= value, else en)
  zh/<id>.ogg   Chinese meaning        (sayzh= value, else zh)
  zh/<did>.ogg  Chinese context of each dialog (D line)
  len.txt       "<relative path>\t<milliseconds>" per file
Mono ogg vorbis, 22.05 kHz, ~32 kbps, leading/trailing silence trimmed (<= 50 ms).

Usage: python gen_audio.py [--only id1,id2,...] [--out DIR]
See README.md for environment setup.
"""
import argparse
import hashlib
import os
import subprocess
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
CONTENT = os.path.join(HERE, "..", "assets", "tvenglish", "content.txt")
EN_VOICE = "af_heart"   # American English, female
ZH_VOICE = "zf_xiaobei"  # Mandarin, female
SPEED = 0.88
SR_IN = 24000
SR_OUT = 22050
THRESH = 0.004   # ~ -48 dBFS
MIN_MS = 200     # shorter clips are treated as failures
PAD_MS = 40      # kept silence at each end (<= 50)


def parse(path):
    """Return list of (kind, id, text) jobs: kind 'en' or 'zh'."""
    jobs = []
    for line in open(path, encoding="utf-8"):
        line = line.rstrip("\n")
        if not line or line.startswith("#"):
            continue
        c = line.split("\t")
        if c[0] == "W":
            say = sayzh = None
            for x in c[5:]:
                if x.startswith("say="):
                    say = x[4:]
                elif x.startswith("sayzh="):
                    sayzh = x[6:]
            jobs.append(("en", c[1], say or c[2]))
            jobs.append(("zh", c[1], sayzh or c[3]))
        elif c[0] == "D":
            jobs.append(("zh", c[1], c[2]))
    return jobs


def verify_models():
    """Check tools/models/* against models.sha256 (pinned HF revision)."""
    for line in open(os.path.join(HERE, "models.sha256")):
        digest, rel = line.split()
        p = os.path.join(HERE, rel)
        if not os.path.exists(p):
            sys.exit("missing %s - see README.md (model download)" % rel)
        h = hashlib.sha256()
        with open(p, "rb") as f:
            for blk in iter(lambda: f.read(1 << 20), b""):
                h.update(blk)
        if h.hexdigest() != digest:
            sys.exit("sha256 mismatch for %s (delete it and re-download)" % rel)


def trim(a):
    idx = np.where(np.abs(a) > THRESH)[0]
    if len(idx) == 0:
        return a
    pad = int(SR_IN * PAD_MS / 1000)
    return a[max(0, idx[0] - pad): idx[-1] + 1 + pad]


def encode(a, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".part"
    p = subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(SR_IN), "-ac", "1", "-i", "-",
         "-ar", str(SR_OUT), "-ac", "1", "-c:a", "libvorbis", "-b:a", "32k", "-f", "ogg", tmp],
        input=a.astype("<f4").tobytes())
    if p.returncode:
        if os.path.exists(tmp):
            os.remove(tmp)
        sys.exit("ffmpeg failed for " + path)
    os.replace(tmp, path)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only", help="comma separated ids")
    ap.add_argument("--out", default=os.path.join(HERE, "..", "assets", "tvenglish"))
    args = ap.parse_args()
    only = set(args.only.split(",")) if args.only else None
    jobs = parse(CONTENT)
    if only:
        known = {j[1] for j in jobs}
        miss = only - known
        if miss:
            sys.exit("unknown ids: " + ",".join(sorted(miss)))
        jobs = [j for j in jobs if j[1] in only]

    verify_models()
    os.environ.setdefault("HF_HUB_OFFLINE", "1")
    from kokoro import KPipeline, KModel
    # Model files are kept in tools/models/ (not in git); see README.md.
    md = os.path.join(HERE, "models")
    model = KModel(repo_id="hexgrad/Kokoro-82M", config=os.path.join(md, "config.json"),
                   model=os.path.join(md, "kokoro-v1_0.pth"))
    pipes = {"en": KPipeline(lang_code="a", repo_id="hexgrad/Kokoro-82M", model=model),
             "zh": KPipeline(lang_code="z", repo_id="hexgrad/Kokoro-82M", model=model)}
    voices = {k: os.path.join(md, "voices", v + ".pt")
              for k, v in (("en", EN_VOICE), ("zh", ZH_VOICE))}
    lens = {}
    for kind, id_, text in jobs:
        parts = [np.asarray(au, dtype=np.float32)
                 for _, _, au in pipes[kind](text, voice=voices[kind], speed=SPEED)]
        rel = "%s/%s.ogg" % (kind, id_)
        if not parts:
            sys.exit("no audio produced for %s (%s)" % (id_, rel))
        a = trim(np.concatenate(parts))
        if len(a) == 0 or float(np.max(np.abs(a))) <= THRESH or len(a) * 1000 / SR_IN < MIN_MS:
            sys.exit("empty/silent/too short clip (<%d ms) for id %s (%s)" % (MIN_MS, id_, rel))
        encode(a, os.path.join(args.out, rel))
        lens[rel] = int(round(len(a) * 1000 / SR_IN))
        print("%-28s %5d ms  %s" % (rel, lens[rel], text))
    if not only:  # full run: drop clips whose id is no longer in content.txt
        keep = set(lens)
        for sub in ("en", "zh"):
            d = os.path.join(args.out, sub)
            if os.path.isdir(d):
                for fn in os.listdir(d):
                    if fn.endswith((".ogg", ".part")) and "%s/%s" % (sub, fn) not in keep:
                        os.remove(os.path.join(d, fn))
                        print("removed stale %s/%s" % (sub, fn))
    lp = os.path.join(args.out, "len.txt")
    old = {}
    if only and os.path.exists(lp):  # partial run: keep other entries
        for l in open(lp, encoding="utf-8"):
            k, v = l.rstrip("\n").split("\t")
            old[k] = int(v)
    old.update(lens)
    with open(lp, "w", encoding="utf-8") as f:
        for k in sorted(old):
            f.write("%s\t%d\n" % (k, old[k]))


if __name__ == "__main__":
    main()
