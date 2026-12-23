"""每張天氣背景都要看得出來：太暗或整片平平的就擋下，不發佈。"""
import glob, sys
from PIL import Image, ImageStat
bad = 0
for f in sys.argv[1:] or sorted(glob.glob('shots/10_*_a.png')):
    im = Image.open(f).convert('L')
    w, h = im.size
    sky = im.crop((0, int(h * .10), w, int(h * .28))).resize((200, 80), Image.BOX)   # above the city name, no text
    px = sorted(sky.getdata())
    mean, spread = ImageStat.Stat(sky).mean[0], px[int(len(px) * .97)] - px[int(len(px) * .03)]
    ok = mean >= 32 and spread >= 14
    bad += not ok
    print(f'{"OK " if ok else "BAD"} {f} brightness={mean:.0f} spread={spread}')
if bad:
    print(f'::error::{bad} 張背景圖太暗或看不出內容')
    sys.exit(1)
