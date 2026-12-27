"""Makes the files of this directory and prints what Pillow and OpenCV read from them, for ImageDecoderSuite.

Run: python make.py [<folder with asphalt_01 and asphalt_pit_lane of polyhaven.com, 2K JPG, CC0>]
"""
import io, random, struct, sys, zlib
from pathlib import Path

import cv2
import numpy as np
from PIL import Image, ImageCms

here = Path(__file__).parent
images, blocks = here / "images", here / "blocks"
W, H = 7, 5


def png(name, bits, color, rows, *chunks, interlace=0):
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))
    header = struct.pack(">IIBBBBB", W, H, bits, color, 0, 0, interlace)
    body = b"".join(b"\0" + bytes(row) for row in rows)
    (images / name).write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
                                + b"".join(chunk(tag, data) for tag, data in chunks)
                                + chunk(b"IDAT", zlib.compress(body)) + chunk(b"IEND", b""))


def samples(channels, top, seed):
    rng = random.Random(seed)
    return [[rng.randint(0, top) for _ in range(W * channels)] for _ in range(H)]


def packed(rows, bits):
    result = []
    for row in rows:
        text = "".join(format(v, f"0{bits}b") for v in row)
        text += "0" * (-len(text) % 8)
        result.append([int(text[i:i + 8], 2) for i in range(0, len(text), 8)])
    return result


def wide(rows):
    return [[b for v in row for b in (v >> 8, v & 255)] for row in rows]


palette = random.Random(0).randbytes(16 * 3)
png("gray8.png", 8, 0, samples(1, 255, 1))
png("gray8-gamma.png", 8, 0, samples(1, 255, 1), (b"gAMA", struct.pack(">I", 100000)))
png("gray1.png", 1, 0, packed(samples(1, 1, 2), 1))
png("gray2.png", 2, 0, packed(samples(1, 3, 3), 2))
png("gray4.png", 4, 0, packed(samples(1, 15, 4), 4))
png("gray16.png", 16, 0, wide(samples(1, 65535, 5)))
png("gray-alpha8.png", 8, 4, samples(2, 255, 6))
png("gray-alpha16.png", 16, 4, wide(samples(2, 65535, 7)))
png("rgb8.png", 8, 2, samples(3, 255, 8))
png("rgb16.png", 16, 2, wide(samples(3, 65535, 9)))
png("rgba8.png", 8, 6, samples(4, 255, 10))
png("rgba16.png", 16, 6, wide(samples(4, 65535, 11)))
png("palette8.png", 8, 3, samples(1, 15, 12), (b"PLTE", palette))
png("palette4-alpha.png", 4, 3, packed(samples(1, 15, 13), 4), (b"PLTE", palette), (b"tRNS", bytes(range(0, 240, 20))))
key = samples(3, 255, 14)
png("rgb8-key.png", 8, 2, key, (b"tRNS", struct.pack(">HHH", *key[0][:3])))
Image.fromarray(np.array(samples(3, 255, 15), np.uint8).reshape(H, W, 3)).save(images / "rgb8-profile.png",
    icc_profile=ImageCms.ImageCmsProfile(ImageCms.createProfile("sRGB")).tobytes())

y, x = np.mgrid[0:24, 0:40]
smooth = np.stack([40 + 5 * x, 220 - 7 * y, 60 + 3 * x + 2 * y], 2).clip(0, 255).astype(np.uint8)
Image.fromarray(smooth).save(images / "ycbcr-444.jpg", quality=95, subsampling=0)
Image.fromarray(smooth).save(images / "ycbcr-420.jpg", quality=95, subsampling=2)
Image.fromarray(smooth).save(images / "ycbcr-progressive.jpg", quality=95, progressive=True)
Image.fromarray(smooth).save(images / "ycbcr-profile.jpg", quality=95, subsampling=0,
    icc_profile=ImageCms.ImageCmsProfile(ImageCms.createProfile("sRGB")).tobytes())
Image.fromarray(smooth[:, :, 0]).save(images / "gray.jpg", quality=95)
Image.fromarray(smooth).convert("CMYK").save(images / "cmyk.jpg", quality=95)

if len(sys.argv) > 1:
    for source, name in (("asphalt_01/asphalt_01_diff_2k.jpg", "photograph.jpg"),
                         ("asphalt_pit_lane/asphalt_pit_lane_nor_gl_2k.jpg", "normals.jpg"),
                         ("asphalt_01/asphalt_01_nor_gl_2k.jpg", "normals-rough.jpg")):
        Image.open(Path(sys.argv[1]) / source).crop((512, 512, 768, 768)).save(images / name, quality=95, subsampling=0)


def texels(path):
    """Eight bits a channel, rounded; Pillow would cut 16 bits, so those are read by OpenCV."""
    image = Image.open(path)
    if "16" in path.name:
        raw = cv2.imread(str(path), cv2.IMREAD_UNCHANGED).astype(int)
        raw = raw[..., None] if raw.ndim == 2 else raw
        order = {1: (0, 0, 0), 3: (2, 1, 0), 4: (2, 1, 0, 3)}[raw.shape[2]]
        eight = (raw[..., order] + 128) // 257
        return eight if eight.shape[2] == 4 else np.dstack([eight, np.full(eight.shape[:2], 255)])
    return np.array(image.convert("RGBA")).astype(int)


for path in sorted(images.glob("*")):
    if path.name in ("cmyk.jpg", "photograph.jpg", "normals.jpg", "normals-rough.jpg"):
        continue
    read = texels(path)
    h, w = read.shape[:2]
    places = [(0, 0), (w - 1, 0), (w // 2, h // 2), (1, h - 1)]
    print(f'    "{path.name}" -> Seq(' + ", ".join("0x%02x%02x%02x%02x" % tuple(read[y, x]) for x, y in places) + "),")

rng = random.Random(42)
data = bytearray()
for i in range(256):
    mode = i % 8
    block = bytearray(rng.randrange(256) for _ in range(16))
    block[0] = (block[0] & ~((2 << mode) - 1) | 1 << mode) & 255
    data += block
header = struct.pack("<4sIIIIIII44x", b"DDS ", 124, 0x81007, 64, 64, 4096, 0, 0) + struct.pack("<II4sIIIII", 32, 4, b"DX10", 0, 0, 0, 0, 0)
header += struct.pack("<IIIII", 0x1000, 0, 0, 0, 0)
(blocks / "random.blocks").write_bytes(data)
for name, dxgi in (("bc7", 98), ("bc5", 83)):
    dds = header + struct.pack("<IIIII", dxgi, 3, 0, 1, 0) + bytes(data)
    Image.open(io.BytesIO(dds)).convert("RGBA").save(blocks / f"{name}-by-pillow.png")

# the same blocks as BC1, which takes 8 bytes for one, so half of them, as BC2 and as BC3; and whole files as Pillow writes them
for name, dxgi, size in (("bc1", 71, len(data) // 2), ("bc2", 74, len(data)), ("bc3", 77, len(data))):
    dds = header + struct.pack("<IIIII", dxgi, 3, 0, 1, 0) + bytes(data[:size])
    Image.open(io.BytesIO(dds)).convert("RGBA").save(blocks / f"{name}-by-pillow.png")
ramp = Image.fromarray(np.dstack([smooth, np.broadcast_to(np.arange(40, dtype=np.uint8) * 6, (24, 40))]))
for pixel_format in ("DXT1", "DXT3", "DXT5"):
    path = blocks / f"{pixel_format.lower()}.dds"
    ramp.save(path, pixel_format=pixel_format)
    Image.open(path).convert("RGBA").save(blocks / f"{path.stem}-by-pillow.png")
