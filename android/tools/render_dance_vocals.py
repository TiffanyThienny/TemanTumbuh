"""Render original Indonesian vocal stems using eSpeak NG and FFmpeg."""

from argparse import ArgumentParser
from array import array
from pathlib import Path
from subprocess import run
from sys import byteorder
from tempfile import TemporaryDirectory
from wave import open as wave_open

RATE = 22_050
SONGS = {
    "morning": (84, 48, (
        "Pagi datang, matahari terang", "Kita melangkah, satu dua",
        "Buka tangan, sambut harimu", "Hentak pelan, rasakan lagu",
        "Nyala pagi, kita bernyanyi", "Pagi cerah, mari bergerak",
        "Nyala pagi, kita bernyanyi", "Satu dua, kita seru",
    )),
    "high_five": (88, 48, (
        "Tepuk satu, tepuk dua", "Dengar bunyi, ikut irama",
        "Kanan, kiri, ayo bersama", "Gerak pelan, lalu gembira",
        "Tepuk tangan, ikut irama", "Dum tak tak, kita bergaya",
        "Tepuk tangan, ikut irama", "Dum tak tak, sampai jumpa",
    )),
    "parade": (96, 48, (
        "Parade langkah, mulai sekarang", "Kaki ringan, lantai berdendang",
        "Satu langkah, senyum melebar", "Mari bergerak, jangan terburu",
        "Langkah kecil, irama besar", "Kita bergerak, putaran baru",
        "Langkah kecil, irama besar", "Lambaikan tangan, sampai jumpa",
    )),
    "sway": (100, 48, (
        "Ikut irama, ayun bersama", "Tangan naik, tangan turun",
        "Seperti daun, dibuai angin", "Lembut bergerak, kita tersenyum",
        "Ayun bersama, kiri dan kanan", "Tahan sebentar, dengar ketukan",
        "Ayun bersama, kiri dan kanan", "Hentikan langkah, beri tepukan",
    )),
    "move_party": (110, 56, (
        "Pesta gerak, ayo bersiap", "Kaki mengikuti bunyi ketukan",
        "Putar bahu, senyum merekah", "Tangan naik, sambut gembira",
        "Gerak gerak, pesta ceria", "Kaki kanan, kaki kiri",
        "Gerak gerak, pesta ceria", "Satu dua, kita menari",
        "Hore hore, semua ceria", "Terima kasih sudah menari",
    )),
}


def read_pcm(path):
    with wave_open(str(path), "rb") as stream:
        assert stream.getnchannels() == 1 and stream.getframerate() == RATE
        pcm = array("h", stream.readframes(stream.getnframes()))
    if byteorder != "little":
        pcm.byteswap()
    return pcm


def render_phrase(args, scratch, text, target_samples, pitch):
    raw = scratch / "phrase.wav"
    fitted = scratch / "fitted.wav"
    command = [args.espeak, "-v", "id", "-s", "176", "-p", str(pitch), "-w", str(raw)]
    if args.voice_data:
        command.append(f"--path={args.voice_data}")
    run([*command, text], check=True)
    pcm = read_pcm(raw)
    audible = [i for i, sample in enumerate(pcm) if abs(sample) >= 150]
    pcm = pcm[max(0, audible[0] - 220):audible[-1] + 220]
    pace = min(1.8, max(.75, len(pcm) / target_samples))
    if byteorder != "little":
        pcm.byteswap()
    run(
        ["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "pipe:0",
         "-af", f"atempo={pace},highpass=f=105,lowpass=f=6800", str(fitted)],
        input=pcm.tobytes(), check=True,
    )
    return read_pcm(fitted)


def render_song(args, output, scratch, name, bpm, beats, lyrics):
    beat_samples = RATE * 60 / bpm
    samples = [0.0] * round(beat_samples * beats)
    pitches = (49, 56, 52, 46, 58, 51, 58, 47)
    delay = round(.066 * RATE)
    for line, text in enumerate(lyrics):
        start = round((4.24 + line * 4) * beat_samples)
        target = round(beat_samples * (2.9 if line % 2 == 0 else 3.2))
        phrase = render_phrase(args, scratch, text, target, pitches[line % len(pitches)])
        peak = max(abs(sample) for sample in phrase)
        for i, sample in enumerate(phrase):
            at = start + i
            if at >= len(samples):
                break
            envelope = min(1.0, i / 160, (len(phrase) - i) / 220)
            samples[at] += sample * envelope * 16_500 / peak
            if at + delay < len(samples):
                samples[at + delay] += sample * envelope * 1_650 / peak
    pcm = array("h", (max(-32768, min(32767, round(value))) for value in samples))
    if byteorder != "little":
        pcm.byteswap()
    (output / f"{name}.pcm").write_bytes(pcm.tobytes())


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--espeak", default="espeak-ng")
    parser.add_argument("--voice-data", help="Directory containing espeak-ng-data")
    args = parser.parse_args()
    output = Path(__file__).resolve().parents[1] / "app/src/main/assets/dance"
    output.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix="tt-dance-vocals-") as folder:
        for name, (bpm, beats, lyrics) in SONGS.items():
            render_song(args, output, Path(folder), name, bpm, beats, lyrics)
