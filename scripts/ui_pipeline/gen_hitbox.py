from PIL import Image


def hitbox(w, h):
    if not (1 < w <= 256 and 1 < h <= 256):
        raise ValueError((w, h))
    image = Image.new("RGBA", (w, h))
    for point in ((0, 0), (w - 1, h - 1)):
        image.putpixel(point, (255, 255, 255, 1))
    return image
