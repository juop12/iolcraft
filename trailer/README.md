# How the trailer was made

This folder has everything used to make the 58-second trailer. You can
[watch the finished video here](../docs/trailer/IOL_Craft_Trailer_HackaIOL_2026.mp4). The script and
production notes (in Spanish) are in [`out/GUION_FINAL_Y_NOTAS.md`](out/GUION_FINAL_Y_NOTAS.md).

The trailer is an animated web page that gets recorded into a video. The voice is text-to-speech, and every
sound and note of music is generated in code, so there's no third-party music.

| File | What it is |
|---|---|
| `trailer.html` | The trailer as an animated web page; every scene and its timing |
| `assets/` | Logos and the Minecraft scene images |
| `gen_vo.py` | Voice-over: Argentine Spanish TTS (`edge-tts`, voice `es-AR-TomasNeural`) → `audio/vo_*.wav` |
| `gen_audio_mix.py` | Music and sound effects, all synthesized in code (no third-party music), mixed with the voice → `audio/master_mix.wav` |
| `render.mjs` | Records `trailer.html` frame by frame with headless Chrome (puppeteer-core) and muxes it with the audio using ffmpeg |
| `out/previews/` | Still frames used to review the cut |

## Rebuild

You need Node 18+, Python 3.10+, ffmpeg and Google Chrome.

```bash
cd trailer
npm install
python3 -m venv .venv && .venv/bin/pip install edge-tts numpy scipy
.venv/bin/python gen_vo.py         # voice-over
.venv/bin/python gen_audio_mix.py  # music + mix
node render.mjs                    # video
```

The scripts contain absolute paths from the original machine (`/Users/juop12/iolcraft-trailer/...`). Edit them to point at this folder before running.
