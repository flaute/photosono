# photosono

Copy photos and videos into `input/` whenever you like. On each run photosono moves every file out
of `input/`: unique photos and videos go to `originals/`, named by the SHA-256 hash of their
content. Everything else goes to `failures/`, sorted by run and reason. `reports/` says what happened.

## Folders

All in one folder on usbhdd2 (`/mnt/usbhdd2-rw/data/photosono`, mounted as `/data` in the container):

```
input/                                  you copy files here (any subfolders)
originals/a/9/a9f3….jpg                 one copy of every unique photo or video
failures/2026-12-30_10-00-00/           one folder per run that had failures
    corrupted/phone/IMG_0001.jpg        ...sorted by reason, original path and name kept
    unknown-type/  invalid-size/  system-file/  error/
reports/photosono-report.txt            one line per run
reports/2026-12-30_10-00-00-failures.txt   every failure of that run, with the reason
```

Create `input/` once yourself. If it is missing (disk not mounted), photosono does nothing at all.

## What happens to a file in `input/`

A run only touches `input/` once nothing in it (no file, temp file or folder) has changed for
`PHOTOSONO_MIN_FILE_AGE` (10 min). Until then the copy is taken to be still running and everything
stays where it is, so a long `rsync` or `cp` into `input/` is never disturbed. When it has
finished, the next run after 10 quiet minutes handles everything.

| Situation | Goes to |
|---|---|
| New photo or video | `originals/a/9/<hash>.<ext>` |
| Same content already in `originals` (compared byte for byte) | deleted, listed in the failures report |
| Not a photo or video | `failures/<run>/unknown-type/…` |
| Photo/video that can't be read or is cut off | `failures/<run>/corrupted/…` |
| Smaller than min width × min height | `failures/<run>/invalid-size/…` |
| `._*`, `.DS_Store`, `Thumbs.db`, files in `@eaDir`, hidden folders … | `failures/<run>/system-file/…` |
| Any other problem (e.g. permission denied) | `failures/<run>/error/…`, or left in `input/` if it can't even be moved |

The type is detected from the content, not the name. Extensions in `originals` are normalized:
`.JPG`, `.jpeg` → `.jpg`, `.HEIC` → `.heic`, `.tiff` → `.tif`, `.m4v`/`.3gp` → `.mp4`.
Supported: JPEG, PNG, GIF, BMP, WebP, HEIC/HEIF, AVIF, TIFF, camera RAW (DNG, CR2, CR3, CRW,
NEF, ARW, ORF, RAF, RW2, PEF, SRW), MP4/M4V/3GP, MOV, AVI.

Stored photos get the permissions `644`, so other apps (e.g. Immich) can read them however they were copied in.

Emptied subfolders stay in `input/`, because a copy that has just started may still need them. Delete them
yourself whenever nothing is being copied.

## Reports

`reports/photosono-report.txt` (newest 1000 lines kept):

```
2026-12-30 10:00:00  60 to originals, 6 failures: 2 duplicates, 1 unknown type, 1 corrupted, 1 too small, 1 system file, 0 errors -> 2026-12-30_10-00-00-failures.txt (0.4s)
2026-12-30 11:00:00  0 to originals, 0 failures (0.0s)
```

`reports/2026-12-30_10-00-00-failures.txt`:

```
photosono run 2026-12-30 10:00:00: 6 failures
Moved to failures/2026-12-30_10-00-00/<category>/<path below>, except duplicates (deleted) and where it says "left in input".

invalid-size  icon.png  -  too small: 32x32, minimum 100x100
system-file   phone-backup/.DS_Store  -  system file
unknown-type  phone-backup/notes.txt  -  not a photo or video
duplicate     phone-backup/IMG_9761.HEIC  -  deleted, same content as originals/3/d/3da7….heic
corrupted     cut-off.jpg  -  JPEG is cut off (no end-of-image marker)
```

## Running

photosono runs once at startup and again `PHOTOSONO_SCAN_INTERVAL` after each run has finished.
`docker compose restart` starts a run right away.

```sh
docker compose up -d --build
docker compose logs -f
```

In an unprivileged Proxmox LXC, set `PHOTOSONO_UID`/`PHOTOSONO_GID` (e.g. in a `.env` file next
to `docker-compose.yaml`) to a user that may write the disk.

| Variable                  | Default | Meaning |
|---------------------------|---------|---------|
| `PHOTOSONO_SCAN_INTERVAL` | `15m`   | pause after each run (`1h`, `6h`, …) |
| `PHOTOSONO_MIN_FILE_AGE`  | `10m`   | how long `input/` must be quiet before a run touches it |
| `PHOTOSONO_MIN_WIDTH`     | `100`   | minimum width in pixels; `0` turns the check off |
| `PHOTOSONO_MIN_HEIGHT`    | `100`   | minimum height in pixels; `0` turns the check off |
| `PHOTOSONO_INPUT_DIR`, `PHOTOSONO_ORIGINALS_DIR`, `PHOTOSONO_FAILURES_DIR`, `PHOTOSONO_REPORTS_DIR` | under `/data` | the four folders |

### Updating the installation on Proxmox

photosono runs in LXC container 102 from a clone in `/opt/photosono`. To update it to the latest
version, run this on the Proxmox host:

```sh
pct exec 102 -- sh -c 'cd /opt/photosono && git pull && docker compose up -d --build'
```

It pulls the latest code and rebuilds the image. If anything changed, the photosono container is
restarted, which also starts a run right away.

Without Docker (Java 25): `mvn package`, then `java -jar target/photosono-0.0.1-SNAPSHOT.jar`
(uses `./data/...` by default).
