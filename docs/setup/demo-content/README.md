# Demo marketplace content (TT-042)

These scripts build the 12 demo materials and load them into the **demo** database only (`temantumbuh_demo`, demo API on 127.0.0.1:8081). They never touch `temantumbuh_utf8` or port 8080.

All content is made offline on this machine. Nothing is downloaded:
- PDFs (worksheets and picture stories) are drawn with Python.
- The melodies are public-domain children's tunes, synthesised as WAV.
- The English vocabulary audio uses the Windows English TTS voice. Windows has no Indonesian voice, so there is no spoken Indonesian audio.
- MP3 and MP4 files are encoded with Windows WinRT (`winrt-media.ps1`: MediaTranscoder, and MediaComposition at 900 kbps).

| Script | What it does |
|---|---|
| `generate.py` | Builds every main file, `-contoh` preview and `-cover.png` into `.tools/demo-content/out/`, plus `manifest.json` |
| `winrt-media.ps1` | `-Mp3 in.wav out.mp3`, or `-Video out.mp4 audio seconds images...` (called by `generate.py`) |
| `load_demo.py --confirm-replace-demo-materials` | Makes a `pg_dump` backup in `.tools/backups/`, deletes the old demo materials and their orders, entitlements, commissions and refunds, inserts the new materials as `APPROVED` with MAIN/PREVIEW/COVER files, copies the files into demo storage, deletes the old storage files, and clears the `tt:v1:*` cache keys in Redis DB 1 |

Each material keeps to the upload limits: main ≤ 50 MB, preview ≤ 10 MB, cover ≤ 2 MB.

Restore the old demo data: `pg_restore --clean -d temantumbuh_demo .tools/backups/temantumbuh_demo-before-tt042-<time>.dump`. The old storage files are gone, so restored materials have no files.
