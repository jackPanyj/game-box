# tvenglish audio generator

Offline TTS with [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M) (Apache-2.0, free to redistribute output).
English: `af_heart` (American, female). Mandarin: `zf_xiaobei` (female). Speed 0.88.
The macOS system voices are NOT used (licence).

## Setup (macOS)

    brew install uv espeak-ng ffmpeg
    uv venv -p 3.12 tvenglish/tools/.venv
    VIRTUAL_ENV=tvenglish/tools/.venv uv pip install kokoro "misaki[zh]" soundfile numpy

Download the model into `tvenglish/tools/models/` (not in the repo; aria2 recommended, plain HF downloads can stall):

    B=https://huggingface.co/hexgrad/Kokoro-82M/resolve/main; cd tvenglish/tools; mkdir -p models/voices
    for f in config.json kokoro-v1_0.pth voices/af_heart.pt voices/zf_xiaobei.pt; do
      aria2c -x16 -s16 --continue -o models/$f $B/$f; done

The venv and `models/` are not in the repo.

## Run

    cd tvenglish/tools
    .venv/bin/python gen_audio.py                       # everything -> ../assets/tvenglish/audio
    .venv/bin/python gen_audio.py --only hello,mr --out /some/dir

Output: `en/<id>.ogg`, `zh/<id>.ogg` (also one per dialog id), and `len.txt` (`<path>\t<ms>`).
Mono ogg vorbis, 22.05 kHz, ~32 kbps, silence trimmed to 40 ms at each end.
Fix a bad reading by adding `say=` / `sayzh=` to the line in `content.txt`, then re-run.
