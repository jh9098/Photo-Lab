"""Generate deterministic synthetic image fixtures for JVM unit tests.

All images are synthetic (gradient + random shapes), no real photos are used.
Usage: python3 tools/make_fixtures.py   (writes app/src/test/resources/fixtures/*.png)

Test variants are stored as PNG (lossless) after the simulated edit, so the JVM test only needs a
minimal PNG decoder and does not depend on java.awt / javax.imageio (absent from Android unit tests).
"""
import io
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance

OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "test", "resources", "fixtures")


def scene(seed, w=192, h=144):
    rng = np.random.default_rng(seed)
    yy, xx = np.mgrid[0:h, 0:w]
    c0 = rng.integers(40, 200, 3).astype(float)
    c1 = rng.integers(40, 200, 3).astype(float)
    t = xx / w * 0.6 + yy / h * 0.4
    img = np.zeros((h, w, 3))
    for c in range(3):
        img[..., c] = c0[c] * (1 - t) + c1[c] * t
    pil = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    dr = ImageDraw.Draw(pil)
    for _ in range(12):
        x0 = int(rng.integers(0, w)); y0 = int(rng.integers(0, h))
        r = int(rng.integers(8, 40)); col = tuple(int(v) for v in rng.integers(0, 256, 3))
        if rng.random() < 0.5:
            dr.ellipse([x0 - r, y0 - r, x0 + r, y0 + r], fill=col)
        else:
            dr.rectangle([x0 - r, y0 - r, x0 + r, y0 + r], fill=col)
    pil = pil.filter(ImageFilter.GaussianBlur(1.2))
    arr = np.asarray(pil).astype(float) + rng.normal(0, 1.0, (h, w, 3))
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8)).convert("RGB")


def jpeg(im, q):
    b = io.BytesIO()
    im.save(b, "JPEG", quality=q, subsampling=2)
    b.seek(0)
    return Image.open(b).convert("RGB")


def save(im, name):
    path = os.path.join(OUT, name)
    im.save(path, "PNG", optimize=True)
    print(name, im.size, os.path.getsize(path))


def main():
    os.makedirs(OUT, exist_ok=True)
    base = scene(1)
    w, h = base.size
    save(base, "scene1.png")
    save(jpeg(base, 85), "scene1_q85.png")
    save(jpeg(base, 50), "scene1_q50.png")
    save(base.resize((w // 2, h // 2), Image.LANCZOS), "scene1_half.png")
    save(base.resize((w // 4, h // 4), Image.LANCZOS), "scene1_quarter.png")
    save(base.rotate(90, expand=True), "scene1_rot90.png")
    save(base.crop((10, 7, w - 10, h - 7)), "scene1_crop5.png")
    save(base.crop((38, 29, w - 38, h - 29)), "scene1_crop20.png")
    save(ImageEnhance.Brightness(base).enhance(1.15), "scene1_bright115.png")
    for seed in (2, 3):
        save(scene(seed), "scene%d.png" % seed)


if __name__ == "__main__":
    main()
