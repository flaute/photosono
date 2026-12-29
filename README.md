# photosono

Copy photos and videos into an `input` folder whenever you like. photosono picks them up on its
next scan and keeps one copy of every unique file in `originals`, named by the SHA-256 hash of its
content. Then it moves each handled input file to `processed`, where you can check it and delete it.
A short report says what happened.

## Folders

All in one data folder (`/mnt/usbhdd3/data`, mounted as `/data` in the container):

| Folder / file            | What's in it |
|--------------------------|--------------|
| `input/`                 | You copy photos here, in any subfolders. It empties as files are handled. |
| `processed/`             | Every handled input file, with its original name and subfolders. Delete when you like. |
| `originals/a/9/a9f3….jpg`| One copy of every unique photo or video. |
| `invalid-size/`          | Photos/videos smaller than min width × min height. |
| `corrupted/`             | Photos/videos that can't be read or are cut off. |
| `unknown-type/`          | Anything else (original extension kept). |
| `photosono-report.txt`   | One line per scan, plus one line per problem file. |

Create `input/` yourself once. If it is missing (disk not mounted), photosono writes nothing and
notes it in the report.

## What happens to a file in `input/`

1. **Still being copied?** If it changed in the last `PHOTOSONO_MIN_FILE_AGE` (10 minutes), it is
   left for the next scan.
2. **Already stored?** If the same content is already in `originals` or one of the reject folders,
   it counts as a duplicate and nothing is copied.
3. **Otherwise** its type is detected from the content, not the name, and it is copied to
   `originals` or one of the reject folders. Extensions are normalized: `.JPG`, `.jpeg` → `.jpg`,
   `.HEIC` → `.heic`, `.tiff` → `.tif`, `.m4v`/`.3gp` → `.mp4`.
4. **Then** the input file is moved to `processed/` (`name (1).jpg` if that name is taken).
   Files that failed (e.g. permission denied) stay in `input/` and are retried next scan.

System files (`._*`, `.DS_Store`, `Thumbs.db` …) are moved to `processed/` without being stored.
Folders like `@eaDir` and `#recycle` are left alone. Empty subfolders of `input/` are removed on a
later scan.

Supported: JPEG, PNG, GIF, BMP, WebP, HEIC/HEIF, AVIF, TIFF, camera RAW (DNG, CR2, CR3, CRW,
NEF, ARW, ORF, RAF, RW2, PEF, SRW), MP4/M4V/3GP, MOV, AVI.

Copies are written to a hidden `.part` file and renamed when complete, so an interrupted copy never
leaves a broken file in `originals`.

## Report

```
2026-12-29 17:00  63 files: 60 new, 2 duplicates, 1 unknown type, 0 corrupted, 0 too small, 0 errors (0.4s)
    unknown type  phone-backup/notes.txt: not a photo or video
2026-12-29 18:00  1 file: 0 new, 0 duplicates, 0 unknown type, 1 corrupted, 0 too small, 0 errors (0.1s)
    corrupted     cut-off.jpg: JPEG is cut off (no end-of-image marker)
2026-12-29 19:00  0 files: 0 new, 0 duplicates, 0 unknown type, 0 corrupted, 0 too small, 0 errors (0.0s)
```

At most 20 problem lines per scan are listed. Only the newest 1000 lines are kept.

## Running

photosono scans once at startup and again `PHOTOSONO_SCAN_INTERVAL` after each scan has finished.

```sh
docker compose up -d --build
docker compose logs -f
```

In an unprivileged Proxmox LXC, set `PHOTOSONO_UID`/`PHOTOSONO_GID` (e.g. in a `.env` file next
to `docker-compose.yaml`) to the owner of the data folder.

| Variable                  | Default | Meaning |
|---------------------------|---------|---------|
| `PHOTOSONO_SCAN_INTERVAL` | `1h`    | pause after each scan (`15m`, `6h`, …) |
| `PHOTOSONO_MIN_FILE_AGE`  | `10m`   | files changed more recently wait for the next scan |
| `PHOTOSONO_MIN_WIDTH`     | `100`   | minimum width in pixels; `0` turns the check off |
| `PHOTOSONO_MIN_HEIGHT`    | `100`   | minimum height in pixels; `0` turns the check off |
| `PHOTOSONO_INPUT_DIR`, `…_PROCESSED_DIR`, `…_ORIGINALS_DIR`, `…_UNKNOWN_TYPE_DIR`, `…_CORRUPTED_DIR`, `…_INVALID_SIZE_DIR`, `PHOTOSONO_REPORT_FILE` | under `/data` | where each folder is |

Without Docker (Java 25): `mvn package`, then `java -jar target/photosono-0.0.1-SNAPSHOT.jar`
(uses `./data/...` by default).
