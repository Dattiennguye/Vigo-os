import cairocffi as cairo, math, os, cv2, numpy as np, zipfile, shutil

OUT = "/home/claude/build/theme"
shutil.rmtree(OUT, ignore_errors=True)
for d in ["wallpaper", "preview", "_icons/res/drawable-xxhdpi", "_lock/advance"]:
    os.makedirs(f"{OUT}/{d}", exist_ok=True)
W, H = 1080, 2400          # Xiaomi 13 native resolution
S = 192                    # icon canvas
FONT = "Inter"

# ---------- helpers ----------
def squircle(ctx, x, y, s, n=5.0):
    r = s / 2; cx, cy = x + r, y + r
    for i in range(361):
        t = math.radians(i)
        c, si = math.cos(t), math.sin(t)
        px = cx + r * math.copysign(abs(c) ** (2 / n), c)
        py = cy + r * math.copysign(abs(si) ** (2 / n), si)
        ctx.move_to(px, py) if i == 0 else ctx.line_to(px, py)
    ctx.close_path()

def hexc(h, a=1.0):
    h = h.lstrip("#"); return tuple(int(h[i:i+2], 16) / 255 for i in (0, 2, 4)) + (a,)

def grad(ctx, s, c1, c2):
    g = cairo.LinearGradient(0, 0, 0, s)
    g.add_color_stop_rgba(0, *hexc(c1)); g.add_color_stop_rgba(1, *hexc(c2))
    return g

def rrect(ctx, x, y, w, h, r):
    ctx.new_sub_path()
    ctx.arc(x + w - r, y + r, r, -math.pi/2, 0); ctx.arc(x + w - r, y + h - r, r, 0, math.pi/2)
    ctx.arc(x + r, y + h - r, r, math.pi/2, math.pi); ctx.arc(x + r, y + r, r, math.pi, 1.5*math.pi)
    ctx.close_path()

def text(ctx, t, x, y, size, weight=cairo.FONT_WEIGHT_NORMAL, color=(1,1,1,1), anchor="center", face=FONT):
    ctx.select_font_face(face, cairo.FONT_SLANT_NORMAL, weight); ctx.set_font_size(size)
    e = ctx.text_extents(t)
    if anchor == "center": x -= e[4] / 2
    ctx.set_source_rgba(*color); ctx.move_to(x, y); ctx.show_text(t)

WHITE = (1, 1, 1, 1)

# ---------- glyphs (original line-art, iOS-17-inspired style) ----------
def g_phone(c, s):
    c.save(); c.translate(s/2, s/2); c.rotate(math.radians(-35)); c.set_source_rgba(*WHITE)
    c.set_line_width(22); c.set_line_cap(cairo.LINE_CAP_ROUND)
    c.arc(18, 0, 48, math.radians(125), math.radians(235)); c.stroke()
    for a in (125, 235):
        x, y = 18 + 48*math.cos(math.radians(a)), 48*math.sin(math.radians(a))
        c.save(); c.translate(x, y); c.rotate(math.radians(a)); rrect(c, -14, -20, 28, 40, 12); c.fill(); c.restore()
    c.restore()
def g_msg(c, s):
    c.set_source_rgba(*WHITE); c.save(); c.translate(s/2, s/2 - 6); c.scale(1, 0.78)
    c.arc(0, 0, 58, 0, 2*math.pi); c.restore(); c.fill()
    c.move_to(s/2 - 46, s/2 + 26); c.line_to(s/2 - 60, s/2 + 52); c.line_to(s/2 - 18, s/2 + 36); c.fill()
def g_camera(c, s):
    c.set_source_rgba(0.15, 0.15, 0.17, 1); rrect(c, 34, 62, 124, 82, 18); c.fill()
    rrect(c, 72, 50, 48, 20, 8); c.fill()
    c.set_source_rgba(0.75, 0.75, 0.78, 1); c.arc(96, 103, 30, 0, 2*math.pi); c.fill()
    c.set_source_rgba(0.12, 0.12, 0.14, 1); c.arc(96, 103, 21, 0, 2*math.pi); c.fill()
    c.set_source_rgba(0.35, 0.55, 0.95, 1); c.arc(96, 103, 9, 0, 2*math.pi); c.fill()
def g_gallery(c, s):
    cols = ["#FF9F0A", "#FFD60A", "#30D158", "#64D2FF", "#0A84FF", "#BF5AF2", "#FF375F", "#FF6B3D"]
    for i, col in enumerate(cols):
        c.save(); c.translate(s/2, s/2); c.rotate(i * math.pi / 4)
        c.set_source_rgba(*hexc(col, 0.85)); c.save(); c.translate(0, -30); c.scale(0.55, 1)
        c.arc(0, 0, 30, 0, 2*math.pi); c.restore(); c.fill(); c.restore()
def g_settings(c, s):
    c.set_source_rgba(0.88, 0.88, 0.9, 1); cx = cy = s/2
    for i in range(12):
        c.save(); c.translate(cx, cy); c.rotate(i * math.pi / 6); rrect(c, -8, -66, 16, 24, 4); c.fill(); c.restore()
    c.arc(cx, cy, 50, 0, 2*math.pi); c.fill()
    c.set_source_rgba(0.45, 0.45, 0.5, 1); c.arc(cx, cy, 34, 0, 2*math.pi); c.fill()
    c.set_source_rgba(0.88, 0.88, 0.9, 1); c.arc(cx, cy, 16, 0, 2*math.pi); c.fill()
def g_clock(c, s):
    c.set_source_rgba(*WHITE); c.arc(s/2, s/2, 66, 0, 2*math.pi); c.fill(); c.set_source_rgba(0, 0, 0, 1)
    for i in range(12):
        a = i * math.pi / 6; c.set_line_width(4 if i % 3 == 0 else 2)
        c.move_to(s/2 + 56*math.cos(a), s/2 + 56*math.sin(a)); c.line_to(s/2 + 62*math.cos(a), s/2 + 62*math.sin(a)); c.stroke()
    c.set_line_width(7); c.set_line_cap(cairo.LINE_CAP_ROUND)
    c.move_to(s/2, s/2); c.line_to(s/2 + 26, s/2 - 22); c.stroke()
    c.move_to(s/2, s/2); c.line_to(s/2 - 8, s/2 - 46); c.stroke()
    c.set_source_rgba(1, 0.58, 0, 1); c.set_line_width(3); c.move_to(s/2, s/2); c.line_to(s/2 + 30, s/2 + 40); c.stroke()
def g_weather(c, s):
    c.set_source_rgba(1, 0.84, 0.04, 1); c.arc(80, 76, 32, 0, 2*math.pi); c.fill(); c.set_source_rgba(*WHITE)
    for x, y, r in [(84, 120, 26), (112, 106, 34), (142, 122, 22)]: c.arc(x, y, r, 0, 2*math.pi); c.fill()
    rrect(c, 58, 116, 106, 30, 15); c.fill()
def g_calendar(c, s):
    text(c, "WED", s/2, 56, 26, cairo.FONT_WEIGHT_BOLD, hexc("#FF3B30"))
    text(c, "16", s/2, 146, 84, cairo.FONT_WEIGHT_NORMAL, (0.1, 0.1, 0.1, 1))
def g_calc(c, s):
    for i in range(3):
        for j in range(3):
            col = hexc("#FF9F0A") if j == 2 else (0.36, 0.36, 0.38, 1)
            c.set_source_rgba(*col); c.arc(56 + j*40, 56 + i*40, 16, 0, 2*math.pi); c.fill()
def g_notes(c, s):
    c.set_source_rgba(*hexc("#FFD60A")); c.rectangle(0, 0, s, 48); c.fill()
    c.set_source_rgba(0.82, 0.82, 0.84, 1); c.set_line_width(3)
    for y in (82, 112, 142): c.move_to(28, y); c.line_to(164, y); c.stroke()
def g_folder(c, s):
    c.set_source_rgba(*WHITE); rrect(c, 34, 56, 56, 30, 8); c.fill(); rrect(c, 34, 70, 124, 76, 12); c.fill()
def g_compass(c, s):
    c.set_source_rgba(*WHITE); c.set_line_width(5); c.arc(s/2, s/2, 60, 0, 2*math.pi); c.stroke()
    c.save(); c.translate(s/2, s/2); c.rotate(math.radians(45))
    c.set_source_rgba(1, 0.23, 0.19, 1); c.move_to(0, -48); c.line_to(10, 0); c.line_to(-10, 0); c.fill()
    c.set_source_rgba(*WHITE); c.move_to(0, 48); c.line_to(10, 0); c.line_to(-10, 0); c.fill(); c.restore()
def g_music(c, s):
    c.set_source_rgba(*WHITE); c.arc(70, 130, 20, 0, 2*math.pi); c.fill(); c.arc(130, 118, 20, 0, 2*math.pi); c.fill()
    c.rectangle(80, 50, 10, 82); c.fill(); c.rectangle(140, 40, 10, 80); c.fill()
    c.move_to(80, 50); c.line_to(150, 38); c.line_to(150, 60); c.line_to(80, 72); c.fill()
def g_wave(c, s):
    c.set_source_rgba(1, 0.23, 0.19, 1); c.set_line_width(8); c.set_line_cap(cairo.LINE_CAP_ROUND)
    for i, h in enumerate([16, 34, 58, 40, 70, 44, 24, 12]):
        x = 40 + i * 16; c.move_to(x, s/2 - h/2); c.line_to(x, s/2 + h/2); c.stroke()
def g_mail(c, s):
    c.set_source_rgba(*WHITE); rrect(c, 34, 56, 124, 82, 10); c.fill()
    c.set_source_rgba(*hexc("#1E7CF6")); c.set_line_width(6); c.move_to(40, 62); c.line_to(96, 104); c.line_to(152, 62); c.stroke()
def g_person(c, s):
    c.set_source_rgba(*WHITE); c.arc(s/2, 72, 28, 0, 2*math.pi); c.fill()
    c.save(); c.translate(s/2, 150); c.scale(1, 0.7); c.arc(0, 0, 54, math.pi, 2*math.pi); c.restore(); c.fill()
def g_play(c, s):
    c.set_source_rgba(*WHITE); c.move_to(76, 56); c.line_to(140, 96); c.line_to(76, 136); c.close_path(); c.fill()
def g_shield(c, s):
    c.set_source_rgba(*WHITE); c.move_to(96, 36); c.curve_to(126, 52, 146, 52, 150, 52)
    c.curve_to(150, 110, 130, 140, 96, 158); c.curve_to(62, 140, 42, 110, 42, 52); c.curve_to(46, 52, 66, 52, 96, 36); c.fill()
    c.set_source_rgba(*hexc("#30D158")); c.set_line_width(9); c.set_line_cap(cairo.LINE_CAP_ROUND)
    c.move_to(74, 98); c.line_to(90, 114); c.line_to(120, 82); c.stroke()
def g_brush(c, s):
    for i, col in enumerate(["#FF375F", "#FF9F0A", "#30D158", "#0A84FF"]):
        c.set_source_rgba(*hexc(col)); c.arc(68 + (i % 2) * 56, 68 + (i // 2) * 56, 24, 0, 2*math.pi); c.fill()
def g_rec(c, s):
    c.set_source_rgba(*WHITE); c.set_line_width(7); c.arc(s/2, s/2, 50, 0, 2*math.pi); c.stroke()
    c.set_source_rgba(1, 0.23, 0.19, 1); c.arc(s/2, s/2, 30, 0, 2*math.pi); c.fill()
def g_store(c, s):
    c.set_source_rgba(*WHITE); c.set_line_width(12); c.set_line_cap(cairo.LINE_CAP_ROUND)
    c.move_to(70, 140); c.line_to(110, 52); c.stroke(); c.move_to(122, 140); c.line_to(82, 52); c.stroke()
    c.move_to(50, 112); c.line_to(142, 112); c.stroke()
def g_flash(c, s):
    c.set_source_rgba(*WHITE); rrect(c, 76, 40, 40, 30, 6); c.fill(); rrect(c, 80, 74, 32, 80, 10); c.fill()

# name -> (bg top, bg bottom, glyph, packages)
APPS = [
 ("phone",    "#5CF777", "#0ABE3A", g_phone,    ["com.android.contacts.activities.TwelveKeyDialer", "com.google.android.dialer", "com.android.incallui"]),
 ("messages", "#5CF777", "#0ABE3A", g_msg,      ["com.android.mms", "com.google.android.apps.messaging"]),
 ("camera",   "#F2F2F4", "#C9C9CE", g_camera,   ["com.android.camera"]),
 ("gallery",  "#FFFFFF", "#FFFFFF", g_gallery,  ["com.miui.gallery", "com.google.android.apps.photos"]),
 ("settings", "#9A9AA1", "#5E5E66", g_settings, ["com.android.settings"]),
 ("clock",    "#1C1C1E", "#000000", g_clock,    ["com.android.deskclock"]),
 ("weather",  "#3FA2F7", "#1565D8", g_weather,  ["com.miui.weather2"]),
 ("calendar", "#FFFFFF", "#FFFFFF", g_calendar, ["com.android.calendar", "com.google.android.calendar"]),
 ("calc",     "#2C2C2E", "#1C1C1E", g_calc,     ["com.miui.calculator", "com.google.android.calculator"]),
 ("notes",    "#FFFFFF", "#FFFFFF", g_notes,    ["com.miui.notes"]),
 ("files",    "#5AB8FF", "#1E7CF6", g_folder,   ["com.android.fileexplorer", "com.mi.android.globalFileexplorer", "com.google.android.documentsui"]),
 ("browser",  "#5AB8FF", "#1E7CF6", g_compass,  ["com.android.browser", "com.mi.globalbrowser"]),
 ("music",    "#FF6B81", "#FA233B", g_music,    ["com.miui.player"]),
 ("recorder", "#1C1C1E", "#000000", g_wave,     ["com.android.soundrecorder"]),
 ("mail",     "#5AB8FF", "#1E7CF6", g_mail,     ["com.android.email", "com.google.android.gm"]),
 ("contacts", "#B5B5BB", "#8E8E93", g_person,   ["com.android.contacts"]),
 ("videos",   "#3A3A3C", "#1C1C1E", g_play,     ["com.miui.videoplayer", "com.miui.video"]),
 ("security", "#5CF777", "#0ABE3A", g_shield,   ["com.miui.securitycenter"]),
 ("themes",   "#FFFFFF", "#F2F2F4", g_brush,    ["com.android.thememanager"]),
 ("screenrec","#3A3A3C", "#1C1C1E", g_rec,      ["com.miui.screenrecorder"]),
 ("store",    "#5AB8FF", "#1E7CF6", g_store,    ["com.xiaomi.market", "com.xiaomi.mipicks"]),
 ("compass",  "#1C1C1E", "#000000", g_compass,  ["com.miui.compass"]),
 ("torch",    "#3A3A3C", "#1C1C1E", g_flash,    ["com.miui.torch"]),
]

def icon_surface(app, size=S):
    _, c1, c2, glyph, _ = app
    surf = cairo.ImageSurface(cairo.FORMAT_ARGB32, size, size); c = cairo.Context(surf)
    c.scale(size / S, size / S)
    squircle(c, 0, 0, S); c.clip(); c.set_source(grad(c, S, c1, c2)); c.paint(); glyph(c, S)
    return surf

icon_cache = {}
for app in APPS:
    surf = icon_surface(app); icon_cache[app[0]] = surf
    for pkg in app[4]:
        surf.write_to_png(f"{OUT}/_icons/res/drawable-xxhdpi/{pkg}.png")

# masks for third-party apps (MIUI icon framework)
def write_mask(name, fill):
    surf = cairo.ImageSurface(cairo.FORMAT_ARGB32, S, S); c = cairo.Context(surf)
    squircle(c, 0, 0, S); fill(c); surf.write_to_png(f"{OUT}/_icons/res/drawable-xxhdpi/{name}.png")
write_mask("icon_mask", lambda c: (c.set_source_rgba(1, 1, 1, 1), c.fill()))
write_mask("icon_background", lambda c: (c.set_source(grad(c, S, "#FFFFFF", "#ECECF0")), c.fill()))
write_mask("icon_border", lambda c: (c.set_source_rgba(0, 0, 0, 0.06), c.set_line_width(2), c.stroke()))
with open(f"{OUT}/_icons/transform_config.xml", "w") as f:
    f.write('<?xml version="1.0" encoding="utf-8"?>\n<IconTransform>\n  <PointsMapping>\n'
            '    <Point fromX="0" fromY="0" toX="24" toY="24"/>\n    <Point fromX="192" fromY="0" toX="168" toY="24"/>\n'
            '    <Point fromX="0" fromY="192" toX="24" toY="168"/>\n    <Point fromX="192" fromY="192" toX="168" toY="168"/>\n'
            '  </PointsMapping>\n</IconTransform>\n')

# ---------- wallpaper: original soft-blob gradient (iOS-17-like mood) ----------
def wallpaper(dark=False):
    q = np.zeros((H // 4, W // 4, 3), np.uint8)
    base = (40, 18, 24) if dark else (255, 236, 222)   # BGR
    q[:] = base
    blobs = ([(0.2, 0.25, 140, (255, 120, 60)), (0.85, 0.35, 160, (230, 80, 160)), (0.4, 0.7, 170, (255, 170, 80)),
              (0.9, 0.85, 140, (180, 90, 250)), (0.1, 0.95, 120, (250, 200, 120))])
    for fx, fy, r, col in blobs:
        col = tuple(int(v * (0.55 if dark else 1)) for v in col)
        cv2.circle(q, (int(fx * W / 4), int(fy * H / 4)), r, col, -1, cv2.LINE_AA)
    q = cv2.GaussianBlur(q, (0, 0), 55)
    img = cv2.resize(q, (W, H), interpolation=cv2.INTER_CUBIC)
    noise = np.random.default_rng(1).integers(-3, 4, img.shape, dtype=np.int16)
    return np.clip(img.astype(np.int16) + noise, 0, 255).astype(np.uint8)

home_wp, lock_wp = wallpaper(False), wallpaper(True)
cv2.imwrite(f"{OUT}/wallpaper/default_wallpaper.jpg", home_wp, [cv2.IMWRITE_JPEG_QUALITY, 92])
cv2.imwrite(f"{OUT}/wallpaper/default_lock_wallpaper.jpg", lock_wp, [cv2.IMWRITE_JPEG_QUALITY, 92])
cv2.imwrite(f"{OUT}/_lock/advance/bg.jpg", lock_wp, [cv2.IMWRITE_JPEG_QUALITY, 92])

# ---------- lockscreen (MAML): big clock + date + swipe-up unlock ----------
pill = cairo.ImageSurface(cairo.FORMAT_ARGB32, 300, 14); c = cairo.Context(pill)
rrect(c, 0, 0, 300, 14, 7); c.set_source_rgba(1, 1, 1, 0.9); c.fill(); pill.write_to_png(f"{OUT}/_lock/advance/homebar.png")
for name, glyph in [("torch_btn", g_flash), ("cam_btn", g_camera)]:
    b = cairo.ImageSurface(cairo.FORMAT_ARGB32, 150, 150); c = cairo.Context(b)
    c.arc(75, 75, 75, 0, 2*math.pi); c.set_source_rgba(0.1, 0.1, 0.12, 0.55); c.fill()
    c.translate(75 - 64, 75 - 64); c.scale(0.667, 0.667); glyph(c, S); b.write_to_png(f"{OUT}/_lock/advance/{name}.png")

MANIFEST = '''<?xml version="1.0" encoding="utf-8"?>
<Lockscreen version="2" frameRate="60" screenWidth="1080" displayDesktop="false">
  <Image x="0" y="0" w="1080" h="#screen_height" src="bg.jpg"/>
  <DateTime x="540" y="250" align="center" color="#E6FFFFFF" size="52" bold="true" format="EEEE, d MMMM"/>
  <DateTime x="540" y="320" align="center" color="#FFFFFFFF" size="250" bold="true" format="H:mm"/>
  <Image x="90" y="#screen_height-260" src="torch_btn.png"/>
  <Image x="840" y="#screen_height-260" src="cam_btn.png"/>
  <Unlocker name="unlocker" bounceInitSpeed="2400" bounceAcceleration="3600">
    <StartPoint x="0" y="#screen_height-560" w="1080" h="560">
      <NormalState><Image x="390" y="#screen_height-60" src="homebar.png"/></NormalState>
      <PressedState><Image x="390" y="#screen_height-60" src="homebar.png" alpha="160"/></PressedState>
    </StartPoint>
    <EndPoint x="0" y="0" w="1080" h="#screen_height*0.55">
      <Path x="0" y="0" tolerance="1080">
        <Position x="0" y="0"/>
        <Position x="0" y="0-#screen_height"/>
      </Path>
    </EndPoint>
  </Unlocker>
</Lockscreen>
'''
open(f"{OUT}/_lock/advance/manifest.xml", "w").write(MANIFEST)

# ---------- previews ----------
def to_surface(bgr):
    rgba = cv2.cvtColor(bgr, cv2.COLOR_BGR2BGRA)
    surf = cairo.ImageSurface(cairo.FORMAT_ARGB32, W, H); buf = np.ndarray((H, surf.get_stride() // 4, 4), np.uint8, surf.get_data())
    buf[:, :W] = rgba; surf.mark_dirty(); return surf

def status_bar(c, dark_text):
    col = (0, 0, 0, 1) if dark_text else WHITE
    text(c, "9:41", 150, 92, 46, cairo.FONT_WEIGHT_BOLD, col)
    c.set_source_rgba(*col)
    for i in range(4): rrect(c, 820 + i * 18, 82 - 10 - i * 7, 12, 14 + i * 7, 3); c.fill()
    rrect(c, 920, 60, 66, 32, 9); c.set_line_width(3); c.stroke(); rrect(c, 925, 65, 50, 22, 5); c.fill()

surf = to_surface(home_wp); c = cairo.Context(surf); status_bar(c, True)
# widget
rrect(c, 70, 170, 940, 440, 60); c.set_source_rgba(1, 1, 1, 0.55); c.fill()
text(c, "Hà Nội", 130, 270, 50, cairo.FONT_WEIGHT_BOLD, (0, 0, 0, 0.85), "left")
text(c, "21°", 130, 430, 160, cairo.FONT_WEIGHT_NORMAL, (0, 0, 0, 0.85), "left")
text(c, "Nhiều mây · C:24° T:17°", 130, 540, 40, cairo.FONT_WEIGHT_NORMAL, (0, 0, 0, 0.6), "left")
c.save(); c.translate(720, 230); c.scale(1.4, 1.4); g_weather(c, S); c.restore()
names = ["Camera", "Ảnh", "Lịch", "Đồng hồ", "Thời tiết", "Ghi chú", "Máy tính", "Tệp", "Nhạc", "Ghi âm", "Thư", "Cài đặt"]
order = ["camera", "gallery", "calendar", "clock", "weather", "notes", "calc", "files", "music", "recorder", "mail", "settings"]
ISZ, gap = 190, (W - 4 * 190) / 5
for i, key in enumerate(order):
    x = gap + (i % 4) * (ISZ + gap); y = 700 + (i // 4) * 300
    c.set_source_surface(icon_surface(next(a for a in APPS if a[0] == key), ISZ), x, y); c.paint()
    text(c, names[i], x + ISZ / 2, y + ISZ + 46, 34, cairo.FONT_WEIGHT_NORMAL, (0.1, 0.1, 0.1, 1))
# dock
rrect(c, 40, 2010, 1000, 300, 80); c.set_source_rgba(1, 1, 1, 0.45); c.fill()
for i, key in enumerate(["phone", "browser", "messages", "music"]):
    x = gap + i * (ISZ + gap); c.set_source_surface(icon_surface(next(a for a in APPS if a[0] == key), ISZ), x, 2065); c.paint()
surf.write_to_png("/home/claude/build/home.png")

surf2 = to_surface(lock_wp); c = cairo.Context(surf2); status_bar(c, False)
text(c, "Thứ Tư, 16 tháng 12", 540, 300, 52, cairo.FONT_WEIGHT_BOLD, (1, 1, 1, 0.9))
text(c, "9:41", 540, 560, 250, cairo.FONT_WEIGHT_BOLD, WHITE)
for name, x in [("torch_btn", 90), ("cam_btn", 840)]:
    c.set_source_surface(cairo.ImageSurface.create_from_png(f"{OUT}/_lock/advance/{name}.png"), x, H - 260); c.paint()
c.set_source_surface(pill, 390, H - 60); c.paint()
surf2.write_to_png("/home/claude/build/lock.png")

for src, dst in [("home", "preview_icons_0"), ("lock", "preview_lockscreen_0"), ("home", "preview_cover_0")]:
    im = cv2.imread(f"/home/claude/build/{src}.png"); cv2.imwrite(f"{OUT}/preview/{dst}.jpg", im, [cv2.IMWRITE_JPEG_QUALITY, 88])

# side-by-side preview for chat
a, b = cv2.imread("/home/claude/build/home.png"), cv2.imread("/home/claude/build/lock.png")
sbs = np.full((H, W * 2 + 60, 3), 245, np.uint8); sbs[:, :W] = a; sbs[:, W + 60:] = b
cv2.imwrite("/home/claude/build/Preview VIGO iOS17.jpg", cv2.resize(sbs, None, fx=0.45, fy=0.45, interpolation=cv2.INTER_AREA), [cv2.IMWRITE_JPEG_QUALITY, 88])

# ---------- description + pack ----------
open(f"{OUT}/description.xml", "w").write('''<?xml version="1.0" encoding="UTF-8"?>
<theme>
  <title>VIGO iOS17</title>
  <designer>Dat - VIGO</designer>
  <author>Dat - VIGO</author>
  <version>1.0.0</version>
  <uiVersion>13</uiVersion>
  <description>Theme phong cach iOS 17 toi uu cho Xiaomi 13 (1080x2400)</description>
</theme>
''')

def zipdir(src, dst):
    with zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as z:
        for root, _, files in os.walk(src):
            for fn in files:
                p = os.path.join(root, fn); z.write(p, os.path.relpath(p, src))
zipdir(f"{OUT}/_icons", f"{OUT}/icons"); zipdir(f"{OUT}/_lock", f"{OUT}/lockscreen")
shutil.rmtree(f"{OUT}/_icons"); shutil.rmtree(f"{OUT}/_lock")
with zipfile.ZipFile("/home/claude/build/VIGO iOS17 Xiaomi13.mtz", "w", zipfile.ZIP_STORED) as z:
    for root, _, files in os.walk(OUT):
        for fn in files:
            p = os.path.join(root, fn); z.write(p, os.path.relpath(p, OUT))
print("done")
