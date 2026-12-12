"""Generate original royalty-free 2-part trailer soundtrack, cinematic SFX, and mix with Rioplatense VO.

Outputs:
  /Users/juop12/iolcraft-trailer/audio/master_mix.wav  (48 kHz stereo, 58.0 s)
  /Users/juop12/iolcraft-trailer/audio/timeline.json   (exact VO & scene timings for video renderer)
"""
import json
import math
from pathlib import Path
import numpy as np
from scipy import signal
from scipy.io import wavfile

SR = 48000
TOTAL_S = 58.0
N = int(TOTAL_S * SR)
AUDIO_DIR = Path("/Users/juop12/iolcraft-trailer/audio")


def midi_to_hz(m: float) -> float:
    return 440.0 * (2.0 ** ((m - 69.0) / 12.0))


def lowpass(x: np.ndarray, cutoff: float, order: int = 4) -> np.ndarray:
    b, a = signal.butter(order, min(cutoff / (SR / 2), 0.99), btype="low")
    return signal.lfilter(b, a, x, axis=0)


def highpass(x: np.ndarray, cutoff: float, order: int = 2) -> np.ndarray:
    b, a = signal.butter(order, max(cutoff / (SR / 2), 0.001), btype="high")
    return signal.lfilter(b, a, x, axis=0)


def add_stereo(buf: np.ndarray, start_s: float, sig: np.ndarray, gain: float = 1.0, pan: float = 0.0):
    i0 = int(start_s * SR)
    if sig.ndim == 1:
        l_gain = math.cos((pan + 1) * math.pi / 4) * gain
        r_gain = math.sin((pan + 1) * math.pi / 4) * gain
        sig_s = np.stack([sig * l_gain, sig * r_gain], axis=1)
    else:
        sig_s = sig * gain
    i1 = min(N, i0 + len(sig_s))
    if i1 <= max(0, i0):
        return
    src0 = max(0, -i0)
    dst0 = max(0, i0)
    length = i1 - dst0
    buf[dst0:dst0 + length] += sig_s[src0:src0 + length]


def epiano_note(midi: float, dur: float) -> np.ndarray:
    t = np.arange(int(dur * SR)) / SR
    f = midi_to_hz(midi)
    # Warm Rhodes-like FM tone
    mod = np.sin(2 * np.pi * f * 2.0 * t) * np.exp(-t * 4.0) * 1.4
    sig = (
        0.65 * np.sin(2 * np.pi * f * t + mod)
        + 0.25 * np.sin(2 * np.pi * f * 2 * t) * np.exp(-t * 2.5)
        + 0.10 * np.sin(2 * np.pi * f * 3 * t) * np.exp(-t * 5.0)
    )
    atk = np.minimum(1.0, t / 0.015)
    rel = np.exp(-t * 1.15)
    fade = np.minimum(1.0, np.maximum(0.0, (dur - t) / 0.08))
    return sig * atk * rel * fade


def supersaw_pad(midi: float, dur: float, bright: float = 2200.0) -> np.ndarray:
    t = np.arange(int(dur * SR)) / SR
    f = midi_to_hz(midi)
    # Detuned stereo saw-like orchestral strings/brass pad
    detunes_l = [-0.008, -0.003, 0.004]
    detunes_r = [-0.004, 0.003, 0.008]
    l = np.zeros_like(t)
    r = np.zeros_like(t)
    for d in detunes_l:
        l += signal.sawtooth(2 * np.pi * f * (1 + d) * t) / len(detunes_l)
    for d in detunes_r:
        r += signal.sawtooth(2 * np.pi * f * (1 + d) * t) / len(detunes_r)
    stereo = np.stack([l, r], axis=1)
    stereo = lowpass(stereo, bright, order=3)
    env = np.minimum(1.0, t / 0.25) * np.minimum(1.0, np.maximum(0.0, (dur - t) / 0.35))
    return stereo * env[:, None]


def staccato_string(midi: float, dur: float) -> np.ndarray:
    t = np.arange(int(dur * SR)) / SR
    f = midi_to_hz(midi)
    s = (
        0.55 * signal.sawtooth(2 * np.pi * f * t)
        + 0.35 * signal.sawtooth(2 * np.pi * f * 1.003 * t)
        + 0.25 * np.sin(2 * np.pi * f * 0.5 * t)
    )
    s = lowpass(s, 1800, order=3)
    env = np.minimum(1.0, t / 0.008) * np.exp(-t * 11.0)
    return s * env


def taiko_drum(pitch_hi: float = 115.0, pitch_lo: float = 42.0, dur: float = 0.65) -> np.ndarray:
    t = np.arange(int(dur * SR)) / SR
    freq = pitch_lo + (pitch_hi - pitch_lo) * np.exp(-t * 28.0)
    phase = 2 * np.pi * np.cumsum(freq) / SR
    body = np.sin(phase) * np.exp(-t * 6.0)
    rng = np.random.default_rng(42)
    noise = lowpass(rng.standard_normal(len(t)), 900) * np.exp(-t * 25.0) * 0.45
    return np.tanh((body + noise) * 1.6)


def cinematic_boom(dur: float = 2.6, sub_hz: float = 40.0) -> np.ndarray:
    t = np.arange(int(dur * SR)) / SR
    freq = sub_hz + 95.0 * np.exp(-t * 14.0)
    phase = 2 * np.pi * np.cumsum(freq) / SR
    sub = np.sin(phase) * np.exp(-t * 1.6)
    rng = np.random.default_rng(7)
    hit_l = lowpass(rng.standard_normal(len(t)), 650) * np.exp(-t * 3.2) * 0.45
    hit_r = lowpass(rng.standard_normal(len(t)), 650) * np.exp(-t * 3.1) * 0.45
    metallic = (np.sin(2 * np.pi * 110 * t) + 0.5 * np.sin(2 * np.pi * 165 * t)) * np.exp(-t * 2.5) * 0.22
    l = np.tanh((sub + hit_l + metallic) * 1.35)
    r = np.tanh((sub + hit_r + metallic * 0.95) * 1.35)
    fade = np.minimum(1.0, np.maximum(0.0, (dur - t) / 0.2))
    return np.stack([l * fade, r * fade], axis=1)


def riser(dur: float = 2.2) -> np.ndarray:
    t = np.arange(int(dur * SR)) / SR
    u = t / dur
    rng = np.random.default_rng(99)
    n_l = rng.standard_normal(len(t))
    n_r = rng.standard_normal(len(t))
    # Rising pitch sine + filtered noise swell
    freq = 90.0 * (2.0 ** (u * 3.2))
    tone = np.sin(2 * np.pi * np.cumsum(freq) / SR) * 0.25
    env = (u ** 2.4) * np.minimum(1.0, (dur - t) / 0.04)
    l = lowpass(n_l * 0.35 + tone, 3500) * env
    r = lowpass(n_r * 0.35 + tone, 3500) * env
    return np.stack([l, r], axis=1)


def record_stop_glitch(dur: float = 0.55) -> np.ndarray:
    t = np.arange(int(dur * SR)) / SR
    u = t / dur
    freq = 440.0 * np.exp(-u * 3.5)
    tone = np.sin(2 * np.pi * np.cumsum(freq) / SR) * (1 - u) * 0.45
    # Digital square bit-blip (Minecraft transform cue)
    sq = signal.square(2 * np.pi * (220 + 660 * (u > 0.45)) * t) * 0.14 * np.exp(-((t - 0.32) ** 2) / 0.012)
    return np.stack([tone + sq, tone + sq * 0.9], axis=1)


def ui_click() -> np.ndarray:
    t = np.arange(int(0.055 * SR)) / SR
    s = (np.sin(2 * np.pi * 1150 * t) + 0.5 * np.sin(2 * np.pi * 2100 * t)) * np.exp(-t * 95.0)
    return s


def emerald_chime() -> np.ndarray:
    # Bright 2-note crystalline Minecraft emerald / XP orb chime
    dur = 0.55
    t = np.arange(int(dur * SR)) / SR
    s1 = np.sin(2 * np.pi * midi_to_hz(86) * t) * np.exp(-t * 9.0)
    t2 = np.maximum(0.0, t - 0.09)
    m2 = (t >= 0.09).astype(float)
    s2 = np.sin(2 * np.pi * midi_to_hz(93) * t2) * np.exp(-t2 * 7.5) * m2
    return (s1 * 0.45 + s2 * 0.55)


def level_up_fanfare() -> np.ndarray:
    # Classic 4-note ascending chime (D5-F#5-A5-D6)
    dur = 1.1
    t = np.arange(int(dur * SR)) / SR
    out = np.zeros_like(t)
    notes = [(0.0, 74), (0.09, 78), (0.18, 81), (0.28, 86)]
    for onset, m in notes:
        mask = (t >= onset).astype(float)
        dt = np.maximum(0.0, t - onset)
        f = midi_to_hz(m)
        tone = (np.sin(2 * np.pi * f * dt) + 0.35 * np.sin(2 * np.pi * f * 2 * dt)) * np.exp(-dt * 4.5)
        out += tone * mask * 0.35
    return out


def simple_reverb(stereo: np.ndarray, mix: float = 0.22) -> np.ndarray:
    out = stereo.copy()
    delays_ms = [29, 43, 67, 97, 131]
    gains = [0.32, 0.25, 0.19, 0.14, 0.09]
    for d_ms, g in zip(delays_ms, gains):
        d = int(d_ms * SR / 1000)
        shifted = np.zeros_like(stereo)
        shifted[d:, 0] = stereo[:-d, 1]
        shifted[d:, 1] = stereo[:-d, 0]
        out += shifted * g * mix
    return out


def build_music_and_sfx() -> tuple[np.ndarray, np.ndarray]:
    music = np.zeros((N, 2), dtype=np.float64)
    sfx = np.zeros((N, 2), dtype=np.float64)

    # ===== PART 1: 0.0s - 6.0s Calm Modern Broker Promo =====
    promo_chords = [
        (0.0, [48, 60, 64, 67, 71, 74]),   # Cmaj9
        (1.5, [45, 57, 60, 64, 67, 71]),   # Am9
        (3.0, [41, 53, 57, 60, 64, 69]),   # Fmaj7
        (4.5, [43, 55, 59, 62, 64, 67]),   # G6
    ]
    for start, notes in promo_chords:
        for k, m in enumerate(notes):
            add_stereo(music, start + k * 0.025, epiano_note(m, 1.55), gain=0.14 if k > 0 else 0.19, pan=(k - 2.5) * 0.12)
        # Gentle pluck arpeggio
        for j, m in enumerate(notes[2:5]):
            add_stereo(music, start + 0.35 + j * 0.35, epiano_note(m + 12, 0.5), gain=0.07, pan=0.25 * (-1) ** j)

    # Hard cut at 6.0s!
    cut_i = int(6.02 * SR)
    music[cut_i:] = 0.0
    fade_cut = np.linspace(1.0, 0.0, int(0.03 * SR))[:, None]
    music[cut_i - len(fade_cut):cut_i] *= fade_cut

    # ===== TRANSITION: 6.0s - 10.5s Surprise + Logos =====
    add_stereo(sfx, 6.00, record_stop_glitch(0.55), gain=0.65)
    add_stereo(sfx, 6.70, riser(2.30), gain=0.55)
    add_stereo(sfx, 9.00, cinematic_boom(1.8, sub_hz=44.0), gain=0.72)     # Latverians presenta
    add_stereo(sfx, 10.35, cinematic_boom(2.4, sub_hz=36.0), gain=0.95)    # IOL Craft SLAM!
    add_stereo(sfx, 10.38, emerald_chime(), gain=0.55)

    # ===== PART 2: 10.4s - 55.0s Epic Trailer Score (124 BPM, D minor heroic) =====
    bpm = 124.0
    beat = 60.0 / bpm  # ~0.4839s
    bar = beat * 4     # ~1.9355s

    # Progression: Dm -> Bb -> F -> C (heroic video game trailer!)
    prog = [
        (50, [50, 57, 62, 65, 69]),  # Dm
        (46, [46, 53, 58, 62, 65]),  # Bb
        (41, [41, 48, 53, 57, 60]),  # F
        (48, [48, 55, 60, 64, 67]),  # C
    ]
    t0 = 10.45
    bar_idx = 0
    while t0 + bar_idx * bar < 54.6:
        bs = t0 + bar_idx * bar
        root, chord = prog[bar_idx % 4]
        # Crescendo energy curve across the trailer (builds strongly to climax at 46-54s!)
        progress = min(1.0, max(0.0, (bs - 10.45) / 42.0))
        # Slight playful dip on Cleric/Nitwit (38-42s)
        playful = 38.0 <= bs < 41.8
        energy = 0.55 + 0.45 * progress
        if playful:
            energy *= 0.72

        # 1) Epic orchestral brass/strings pad
        bright = 1400.0 + 1800.0 * progress
        for k, m in enumerate(chord):
            add_stereo(music, bs, supersaw_pad(m, bar + 0.15, bright=bright), gain=0.075 * energy * (1.2 if k == 0 else 1.0))

        # 2) Driving 8th-note ostinato bass & strings
        ost_notes = [root, root, root + 7, root, root + 12, root, root + 7, root + 5]
        for step in range(8):
            st = bs + step * (beat / 2.0)
            if st >= 54.75:
                break
            accent = 1.25 if step in (0, 3, 6) else 0.82
            add_stereo(music, st, staccato_string(ost_notes[step], 0.24), gain=0.14 * energy * accent, pan=-0.25 if step % 2 == 0 else 0.25)

        # 3) Heroic top melody motif on key bars
        if bar_idx >= 1 and not playful:
            mel = [(0.0, chord[-1] + 12), (1.5 * beat, chord[-2] + 12), (2.5 * beat, chord[-1] + 12), (3.0 * beat, chord[-3] + 12)]
            for off, m in mel:
                if bs + off < 54.5:
                    add_stereo(music, bs + off, epiano_note(m, 0.65), gain=0.075 * energy, pan=0.18)

        # 4) Epic trailer percussion (taiko hits)
        drum_steps = [0.0, 1.5 * beat, 2.0 * beat, 3.0 * beat, 3.5 * beat] if progress > 0.35 else [0.0, 2.0 * beat, 3.5 * beat]
        if playful:
            drum_steps = [0.0, 2.0 * beat]
        for ds in drum_steps:
            if bs + ds < 54.7:
                is_down = ds == 0.0
                add_stereo(music, bs + ds, taiko_drum(125 if is_down else 95, 42 if is_down else 52),
                           gain=(0.34 if is_down else 0.20) * energy)

        bar_idx += 1

    # Clean dramatic resolve chord + cutoff at 54.9s
    resolve_end = int(55.0 * SR)
    fade_len = int(0.45 * SR)
    music[resolve_end - fade_len:resolve_end] *= np.linspace(1.0, 0.0, fade_len)[:, None]
    music[resolve_end:] = 0.0

    # ===== TARGETED GAME / TRAILER SFX =====
    # Building reveal whoosh
    add_stereo(sfx, 11.7, riser(0.55), gain=0.25)
    # Terminal clicks + AAPL certificate chime
    for tc in [22.8, 24.0, 25.1, 26.0]:
        add_stereo(sfx, tc, ui_click(), gain=0.48)
    add_stereo(sfx, 26.35, emerald_chime(), gain=0.65)
    # Armorer offer menu + accept + execution chime
    add_stereo(sfx, 31.2, ui_click(), gain=0.45)
    add_stereo(sfx, 33.4, ui_click(), gain=0.52)
    add_stereo(sfx, 36.1, emerald_chime(), gain=0.68)
    # Cleric -> Nitwit comedic pop
    add_stereo(sfx, 39.8, ui_click(), gain=0.45)
    # Vault + Level Up fanfare ("Nivel 3: Diversificado")
    add_stereo(sfx, 44.1, level_up_fanfare(), gain=0.62)
    # Split screen MCP riser + impact
    add_stereo(sfx, 45.4, riser(0.75), gain=0.32)
    add_stereo(sfx, 46.15, cinematic_boom(1.1, sub_hz=45.0), gain=0.45)
    # Closing night reveal boom + IOL Craft final logo chime
    add_stereo(sfx, 51.0, cinematic_boom(1.4, sub_hz=42.0), gain=0.55)
    add_stereo(sfx, 53.6, emerald_chime(), gain=0.45)
    # FINAL SIGNATURE: 55.0 - 58.0 ("Made by Latverians" deep boom, NO voice)
    add_stereo(sfx, 55.15, cinematic_boom(2.7, sub_hz=35.0), gain=0.98)

    music = simple_reverb(music, mix=0.22)
    return music, sfx


def main():
    vo_meta = json.loads((AUDIO_DIR / "vo_meta.json").read_text())

    # Exact VO placement matching the script beats (0:00-0:58)
    placements = [
        ("vo_01_promo", 0.12),      # 0.12 .. 5.88
        ("vo_02_twist", 6.18),      # 6.18 .. 8.91
        ("vo_03_building", 12.60),  # 12.60 .. 15.52
        ("vo_04_terminal", 22.30),  # 22.30 .. 24.50
        ("vo_05_villagers", 28.40), # 28.40 .. 32.74
        ("vo_06_vault", 42.30),     # 42.30 .. 43.94
        ("vo_07_closing", 51.18),   # 51.18 .. 54.76
    ]

    vo_track = np.zeros((N, 2), dtype=np.float64)
    vo_mask = np.zeros(N, dtype=np.float64)
    timeline_vo = []

    for key, start_s in placements:
        info = vo_meta[key]
        sr_in, data = wavfile.read(info["wav"])
        assert sr_in == SR
        arr = data.astype(np.float64) / 32768.0
        if arr.ndim == 1:
            arr = np.stack([arr, arr], axis=1)
        i0 = int(start_s * SR)
        i1 = min(N, i0 + len(arr))
        length = i1 - i0
        vo_track[i0:i1] += arr[:length] * 1.05
        # Mark ducking window with 0.15s pre/post padding
        d0 = max(0, i0 - int(0.15 * SR))
        d1 = min(N, i1 + int(0.20 * SR))
        vo_mask[d0:d1] = 1.0
        end_s = round(start_s + length / SR, 3)
        timeline_vo.append({
            "id": key,
            "start": start_s,
            "end": end_s,
            "text": info["text"],
        })
        print(f"Placed {key}: {start_s:.2f}s -> {end_s:.2f}s  ({info['text']})")

    # Smooth ducking envelope: 1.0 when silent, 0.36 when narrator speaks
    win = int(0.22 * SR)
    kernel = np.hanning(win)
    kernel /= kernel.sum()
    smooth_mask = np.convolve(vo_mask, kernel, mode="same")
    duck = 1.0 - 0.62 * np.clip(smooth_mask, 0.0, 1.0)

    music, sfx = build_music_and_sfx()
    master = music * duck[:, None] * 0.85 + sfx * 0.85 + vo_track * 1.0

    # Gentle soft limiter + normalize to -1.0 dBFS peak
    master = np.tanh(master * 0.92)
    peak = np.max(np.abs(master)) + 1e-9
    master = master / peak * 0.92

    out_wav = AUDIO_DIR / "master_mix.wav"
    wavfile.write(str(out_wav), SR, (master * 32767.0).astype(np.int16))
    (AUDIO_DIR / "timeline.json").write_text(json.dumps({"duration": TOTAL_S, "vo": timeline_vo}, indent=2, ensure_ascii=False))
    print(f"Master mix written: {out_wav} ({TOTAL_S}s, peak={peak:.2f})")


if __name__ == "__main__":
    main()
