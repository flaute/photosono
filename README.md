# photosono

Collects every unique photo and video from an input folder into one archive, named by the
SHA-256 hash of its content. Identical files are stored once, however often or under whatever
name they appear in the input. The input is only ever read.

## What happens to each file

| Found                                            | Copied to                         |
|--------------------------------------------------|-----------------------------------|
| New photo or video                               | `originals/a/9/a9f3….jpg`         |
| Same content already stored                      | nothing (counted as already stored) |
| Photo/video smaller than min width × min height  | `invalid-size/…`                  |
| Photo/video that can't be read or is cut off     | `corrupted/…`                     |
| Any other file                                   | `unknown-type/…` (original extension kept) |
| `._*`, `.DS_Store`, `Thumbs.db`, hidden folders, `@eaDir`, `#recycle`, `$RECYCLE.BIN` | skipped |

The type is detected from the file's content, not its name, and the extension is normalized:
`.JPG`, `.jpeg` → `.jpg`, `.HEIC`/`.heif` → `.heic`, `.tiff` → `.tif`, `.m4v`/`.3gp` → `.mp4`.

Supported: JPEG, PNG, GIF, BMP, WebP, HEIC/HEIF, AVIF, TIFF, camera RAW (DNG, CR2, CR3, CRW,
NEF, ARW, ORF, RAF, RW2, PEF, SRW), MP4/M4V/3GP, MOV, AVI.

Copies are written to a hidden `.part` file first and renamed when complete, so a crash or
unplugged disk never leaves a half-copied file under a final name.

## Running

photosono scans once at startup and again `PHOTOSONO_SCAN_INTERVAL` after each scan has finished.

```sh
docker compose up -d --build
docker compose logs -f
```

Edit the volume paths in `docker-compose.yaml` first. If you run it in an unprivileged
Proxmox LXC, set `PHOTOSONO_UID`/`PHOTOSONO_GID` (e.g. in a `.env` file) to the owner of the
output folders.

| Variable                     | Default | Meaning                                      |
|------------------------------|---------|----------------------------------------------|
| `PHOTOSONO_SCAN_INTERVAL`    | `1h`    | pause after each scan (`30m`, `6h`, `24h`, …) |
| `PHOTOSONO_MIN_WIDTH`        | `100`   | minimum width in pixels; `0` turns it off    |
| `PHOTOSONO_MIN_HEIGHT`       | `100`   | minimum height in pixels; `0` turns it off   |
| `PHOTOSONO_INPUT_DIR` etc.   | `/input`, `/originals`, `/unknown-type`, `/corrupted`, `/invalid-size` in the container |

Without Docker (Java 25):

```sh
mvn package
PHOTOSONO_INPUT_DIR=~/pics PHOTOSONO_ORIGINALS_DIR=~/originals java -jar target/photosono-0.0.1-SNAPSHOT.jar
```
