import asyncio
import json
import subprocess
from pathlib import Path
import edge_tts

OUT_DIR = Path(__file__).resolve().parent / "audio"
OUT_DIR.mkdir(parents=True, exist_ok=True)

# Rioplatense Argentine Spanish voice (TomasNeural)
VOICE = "es-AR-TomasNeural"

LINES = [
    ("vo_01_promo", "Acciones, cedears, bonos, fondos. Invertir con IOL es simple.", "+0%", "-2Hz"),
    ("vo_02_twist", "¿Y si llevaras tus inversiones de IOL... a Minecraft?", "+4%", "-1Hz"),
    ("vo_03_building", "Ahora, en cada aldea, hay un Edificio IOL.", "+4%", "-3Hz"),
    ("vo_04_terminal", "Comprá en la Terminal, al precio de mercado.", "+5%", "-2Hz"),
    ("vo_05_villagers", "O aprovechá las ofertas de los aldeanos: agentes de IA conectados al MCP de IOL.", "+6%", "-2Hz"),
    ("vo_06_vault", "Armá tu cartera y subí de nivel.", "+5%", "-2Hz"),
    ("vo_07_closing", "IOL Craft. Tus inversiones, en tu mundo.", "+0%", "-4Hz"),
]


def get_duration(path: Path) -> float:
    out = subprocess.check_output(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "default=noprint_wrappers=1:nokey=1", str(path)]
    ).decode().strip()
    return float(out)


async def main():
    meta = {}
    for name, text, rate, pitch in LINES:
        mp3 = OUT_DIR / f"{name}.mp3"
        wav = OUT_DIR / f"{name}.wav"
        comm = edge_tts.Communicate(text, voice=VOICE, rate=rate, pitch=pitch)
        await comm.save(str(mp3))
        # Trim leading/trailing silence and convert to 48kHz stereo wav
        subprocess.run(
            [
                "ffmpeg", "-y", "-i", str(mp3),
                "-af", "silenceremove=start_periods=1:start_silence=0.05:start_threshold=-45dB,areverse,silenceremove=start_periods=1:start_silence=0.05:start_threshold=-45dB,areverse,loudnorm=I=-16:TP=-1.5:LRA=11",
                "-ar", "48000", "-ac", "2", str(wav),
            ],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        dur = get_duration(wav)
        meta[name] = {"text": text, "duration": round(dur, 3), "wav": wav.name}  # relative to audio/
        print(f"{name}: {dur:.2f}s  | {text}")
    (OUT_DIR / "vo_meta.json").write_text(json.dumps(meta, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    asyncio.run(main())
