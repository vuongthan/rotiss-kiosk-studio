import os, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops

OUT = sys.argv[1]  # android/assets dir
os.makedirs(OUT, exist_ok=True)

def rounded_mask(size, box, radius):
    m = Image.new("L", size, 0)
    ImageDraw.Draw(m).rounded_rectangle(box, radius=radius, fill=255)
    return m

def vgrad_alpha(size, box, a_top, a_bot):
    """L image: alpha fading vertically a_top->a_bot inside box, 0 outside."""
    m = Image.new("L", size, 0)
    d = ImageDraw.Draw(m)
    x0, y0, x1, y1 = box
    h = max(1, y1 - y0)
    for y in range(int(y0), int(y1) + 1):
        t = (y - y0) / h
        a = int(round(a_top + (a_bot - a_top) * t))
        d.line([(x0, y), (x1, y)], fill=max(0, min(255, a)))
    return m

def make_glass(path, W, H, margin, radius, accent=None):
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    box = (margin, margin, W - margin, H - margin)

    # 1) Soft ambient drop shadow (symmetric -> 9-slice safe), slight downward bias
    shad = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    sb = (box[0], box[1] + 3, box[2], box[3] + 5)
    ImageDraw.Draw(shad).rounded_rectangle(sb, radius=radius, fill=(10, 18, 40, 90))
    shad = shad.filter(ImageFilter.GaussianBlur(margin * 0.5))
    img = Image.alpha_composite(img, shad)

    mask = rounded_mask((W, H), box, radius)

    if accent is None:
        # Frosted translucent white glass: vertical alpha 150 -> 78
        fill = Image.new("RGBA", (W, H), (255, 255, 255, 0))
        ga = vgrad_alpha((W, H), box, 150, 78)
        ga = ImageChops.multiply(ga, mask)
        fill.putalpha(ga)
        # faint cool tint toward bottom for crystal depth
        tint = Image.new("RGBA", (W, H), (205, 230, 250, 0))
        ta = vgrad_alpha((W, H), box, 0, 42)
        ta = ImageChops.multiply(ta, mask)
        tint.putalpha(ta)
        img = Image.alpha_composite(img, fill)
        img = Image.alpha_composite(img, tint)
        rim_a = 235
    else:
        r, g, b = accent
        # Glossy colored button: lighter top -> deeper bottom, opaque
        top = (min(255, r + 55), min(255, g + 55), min(255, b + 60))
        bot = (max(0, r - 35), max(0, g - 35), max(0, b - 20))
        grad = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        d = ImageDraw.Draw(grad)
        y0, y1 = box[1], box[3]
        hh = max(1, y1 - y0)
        for y in range(int(y0), int(y1) + 1):
            t = (y - y0) / hh
            col = tuple(int(round(top[i] + (bot[i] - top[i]) * t)) for i in range(3))
            d.line([(box[0], y), (box[2], y)], fill=col + (255,))
        grad.putalpha(ImageChops.multiply(grad.getchannel("A"), mask))
        img = Image.alpha_composite(img, grad)
        rim_a = 210

    # 2) Top gloss band (specular) - upper ~45%, fading down, masked
    gloss = Image.new("RGBA", (W, H), (255, 255, 255, 0))
    gy1 = box[1] + (box[3] - box[1]) * 0.46
    ga2 = vgrad_alpha((W, H), (box[0], box[1], box[2], gy1), 120 if accent is None else 150, 0)
    inner = rounded_mask((W, H), (box[0] + 2, box[1] + 2, box[2] - 2, gy1), max(2, radius - 2))
    ga2 = ImageChops.multiply(ga2, inner)
    gloss.putalpha(ga2)
    img = Image.alpha_composite(img, gloss)

    # 3) Subtle chromatic prism edges (cyan up-left, magenta down-right), low alpha
    for (dx, dy, col) in [(-1, -1, (80, 220, 255, 70)), (1, 1, (255, 90, 190, 60))]:
        edge = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        ImageDraw.Draw(edge).rounded_rectangle(
            (box[0] + dx, box[1] + dy, box[2] + dx, box[3] + dy),
            radius=radius, outline=col, width=2)
        edge.putalpha(ImageChops.multiply(edge.getchannel("A"),
                      rounded_mask((W, H), (box[0]-2, box[1]-2, box[2]+2, box[3]+2), radius+2)))
        img = Image.alpha_composite(img, edge)

    # 4) Crisp bright rim
    rim = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(rim).rounded_rectangle(box, radius=radius, outline=(255, 255, 255, rim_a), width=2)
    img = Image.alpha_composite(img, rim)

    img.save(path)
    inset = int(margin + radius)
    print(os.path.basename(path), "%dx%d inset=%d" % (W, H, inset))

# Card panel: 256x256, margin 26, radius 38 -> 9-slice inset 64
make_glass(os.path.join(OUT, "lg2_panel.png"), 256, 256, 26, 38)
# Neutral glass button (media controls): 200x120 pill, margin 16, radius 44 -> inset 60
make_glass(os.path.join(OUT, "lg2_btn.png"), 200, 120, 16, 44)
# Accent (blue) glossy button for active/primary: same geometry
make_glass(os.path.join(OUT, "lg2_btn_active.png"), 200, 120, 16, 44, accent=(37, 99, 235))
print("DONE")
