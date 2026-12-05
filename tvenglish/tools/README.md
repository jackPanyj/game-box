# tvenglish audio generator

Offline TTS with [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M) (Apache-2.0, free to redistribute output).
English: `af_heart` (American, female). Mandarin: `zf_xiaobei` (female). Speed 0.88.
The macOS system voices are NOT used (licence).

## Setup (macOS, Python pinned to 3.12.16 via `.python-version`)

    brew install uv espeak-ng ffmpeg
    uv venv -p 3.12.16 tvenglish/tools/.venv
    VIRTUAL_ENV=tvenglish/tools/.venv uv pip install -r tvenglish/tools/requirements.txt

`requirements.txt` pins every package (`uv pip freeze` of the working venv: kokoro 0.9.4, misaki 0.9.4,
torch 2.15.0, numpy 2.5.5, soundfile 0.14.0, ...), including the spaCy model `en-core-web-sm` 3.8.0.
misaki would otherwise download that model itself on first run; it is installed explicitly here,
so no download happens at generation time.
Note: installing `requirements.txt` needs GitHub access (the spaCy model is a GitHub release wheel).

## Model files (pinned)

Model weights are not in the repo; they live in `tvenglish/tools/models/` (gitignored), pinned to
Hugging Face revision `f3ff3571791e39611d31c381e3a41a3af07b4987`, checksums in `models.sha256`.
Use `curl -C -` (resumable; this worked reliably here - aria2c failed the TLS handshake and
`huggingface_hub` downloads stalled):

    cd tvenglish/tools
    R=f3ff3571791e39611d31c381e3a41a3af07b4987
    B=https://huggingface.co/hexgrad/Kokoro-82M/resolve/$R
    mkdir -p models/voices
    for f in config.json kokoro-v1_0.pth voices/af_heart.pt voices/zf_xiaobei.pt; do
      for i in $(seq 20); do curl -fsSL -C - --max-time 120 -o models/$f $B/$f && break; sleep 2; done; done
    shasum -a 256 -c models.sha256

`gen_audio.py` also verifies these checksums on start and refuses to run on a mismatch.

## Run

    cd tvenglish/tools
    HF_HUB_OFFLINE=1 .venv/bin/python gen_audio.py                  # everything -> ../assets/tvenglish/audio
    HF_HUB_OFFLINE=1 .venv/bin/python gen_audio.py --only hello,mr --out /some/dir

The script sets `HF_HUB_OFFLINE=1` by default (`setdefault`), so huggingface_hub never touches the network once the model is local; the explicit variable is optional.

Output: `en/<id>.ogg`, `zh/<id>.ogg` (also one per dialog id), and `len.txt` (`<path>\t<ms>`).
Mono ogg vorbis, 22.05 kHz, ~32 kbps, silence trimmed to 40 ms at each end.
Fix a bad reading by adding `say=` / `sayzh=` to the line in `content.txt`, then re-run.
