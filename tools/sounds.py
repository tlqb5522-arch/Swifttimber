# Tổng hợp tiếng cây đổ (không dùng bản thu của ai): python tools/sounds.py [thư mục ra]. Cần numpy, scipy, ffmpeg.
import subprocess, sys, os
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve
SR = 44100
OUT = sys.argv[1] if len(sys.argv) > 1 else 'src/main/resources/assets/swifttimber/sounds/tree'
rng = np.random.default_rng(26)

def n(sec): return int(sec * SR)
def band(x, lo, hi, order=2): return sosfilt(butter(order, [lo, hi], 'band', fs=SR, output='sos'), x)
def low(x, hi, order=2): return sosfilt(butter(order, hi, 'low', fs=SR, output='sos'), x)
def high(x, lo, order=2): return sosfilt(butter(order, lo, 'high', fs=SR, output='sos'), x)
def add(buf, x, at, gain=1.0):
    i = int(at * SR); m = min(len(x), len(buf) - i)
    if m > 0: buf[i:i + m] += x[:m] * gain

# Một thớ gỗ gãy: xung nhiễu cực ngắn làm rung thân gỗ (vài tần số riêng, tắt nhanh).
def crack(size=1.0, bright=1.0):
    L = n(0.22); t = np.arange(L) / SR
    ex = rng.normal(size=L) * np.exp(-t / (0.0012 + 0.003 * size * rng.random()))
    ex[:3] += 4
    body = np.zeros(L)
    for f, d, g in ((170, .045, .9), (320, .034, .9), (610, .022, .8), (1050, .015, .7), (1750, .010, .6 * bright), (2900, .006, .5 * bright)):
        f *= rng.uniform(.8, 1.25) / size ** .35
        ir = np.sin(2 * np.pi * f * t + rng.uniform(0, 6)) * np.exp(-t / (d * size ** .4 * rng.uniform(.7, 1.3)))
        body += g * fftconvolve(ex, ir)[:L] * .06
    snap = high(ex, 1800) * .95 * bright
    x = body + snap
    return x / np.max(np.abs(x))

# Lá xào xạc: hàng nghìn chiếc lá chạm nhau, mỗi chạm là một hạt nhiễu 2 - 12 ms ở dải cao, cộng nền gió nhẹ.
def leaves(sec, density):          # density(t 0..1) -> số chạm mỗi giây, độ to
    L = n(sec); out = np.zeros(L + n(.05)); at = 0.0
    while at < sec:
        rate, gain = density(at / sec)
        at += rng.exponential(1 / max(rate, 1))
        if at >= sec: break
        m = n(rng.uniform(.002, .012)); t = np.arange(m) / m
        g = rng.normal(size=m) * np.sin(np.pi * t ** .5) ** 2
        add(out, g, at, gain * rng.lognormal(0, .7))
    out = band(out[:L], 1100, 9500) + .45 * band(out[:L], 500, 1600)
    env = np.interp(np.linspace(0, 1, L), np.linspace(0, 1, 60), [density(q)[1] for q in np.linspace(0, 1, 60)])
    wobble = 1 + .5 * low(rng.normal(size=L), 7) / .012
    bed = band(rng.normal(size=L), 900, 6000) * env * np.clip(wobble, .2, 2)
    out /= np.sqrt(np.mean(out ** 2)) + 1e-9; bed /= np.sqrt(np.mean(bed ** 2)) + 1e-9
    return out + .5 * bed

def thud(f=58, sec=.7):
    L = n(sec); t = np.arange(L) / SR
    x = np.sin(2 * np.pi * (f * t + 26 * .05 * (1 - np.exp(-t / .05)))) * np.exp(-t / .16)
    x += low(rng.normal(size=L), 240, 3) * np.exp(-t / .10) * 5
    x += low(rng.normal(size=L), 900) * np.exp(-t / .03) * 1.2
    a = n(.003); x[:a] *= np.linspace(0, 1, a)
    return x / np.max(np.abs(x))

# Ngoài trời: vài tiếng dội xa, đục dần.
def outdoors(x, wet=.22):
    L = n(.9); t = np.arange(L) / SR
    ir = low(rng.normal(size=L), 2600) * np.exp(-t / .22) * (rng.random(L) < .02)
    ir /= np.sqrt(np.sum(ir ** 2)); y = fftconvolve(x, ir) * wet; y[:len(x)] += x
    return y

def save(name, x, peak=.9, fade=.15):
    x = high(x, 32); x = np.tanh(x / np.max(np.abs(x)) * 1.5) # nén nhẹ cho dày tiếng
    f = n(fade); x[-f:] *= np.linspace(1, 0, f) ** 2; x[:40] *= np.linspace(0, 1, 40)
    x = x / np.max(np.abs(x)) * peak
    os.makedirs(OUT, exist_ok=True)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'f32le', '-ar', str(SR), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '4',
                    '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', f'{OUT}/{name}.ogg'], input=x.astype('<f4').tobytes(), check=True)

for k in (1, 2, 3):   # thân cây nứt toác
    b = np.zeros(n(1.1)); add(b, crack(1.9), .0, 1.0); add(b, thud(95, .3), .0, .35)
    for at in np.cumsum(rng.exponential(.045, 14)): add(b, crack(rng.uniform(.6, 1.6)), at + .02, rng.uniform(.15, .75) * np.exp(-at * 2.2))
    save(f'crack{k}', outdoors(b))

for k in (1, 2):      # thớ gỗ cọt kẹt: dính - trượt, nhịp nhanh dần khi cây nghiêng
    sec = 1.7; b = np.zeros(n(sec + .3)); at = .02; rate = 15.0
    while at < sec:
        q = at / sec; rate = 13 + 55 * q ** 1.6 + 5 * np.sin(at * 9 + k)
        add(b, crack(rng.uniform(1.0, 1.35), .35), at, (.25 + .5 * q) * rng.uniform(.6, 1.1))
        at += max(.006, rng.normal(1, .16) / rate)
    b = band(b, 180, 2600)
    b /= np.max(np.abs(b))
    for at in sec * rng.random(9) ** .6: add(b, crack(rng.uniform(.7, 1.7)), at, rng.uniform(.35, .9))
    save(f'creak{k}', outdoors(b))

for k in (1, 2):      # tán lá rẽ gió, to dần tới lúc chạm đất
    x = leaves(1.7, lambda q: (120 + 2600 * q ** 2, .04 + q ** 2.2))
    save(f'whoosh{k}', x + .5 * np.pad(low(rng.normal(size=len(x)), 420), 0)[:len(x)] * np.linspace(0, 1, len(x)) ** 3 * 8, .75, .08)

for k in (1, 2, 3):   # chạm đất: thân đập đất, cành gãy, lá ập xuống rồi lắng
    b = np.zeros(n(2.6)); add(b, thud(rng.uniform(48, 62)), .0, 1.0); add(b, thud(rng.uniform(70, 90), .4), .09, .5)
    for at in rng.exponential(.20, 30): add(b, crack(rng.uniform(.5, 1.7)), at, rng.uniform(.2, .75) * np.exp(-at * 1.6))
    lv = leaves(2.3, lambda q: (3200 * np.exp(-q * 4.5) + 50, np.exp(-q * 5.0) + .02))
    add(b, lv / np.max(np.abs(lv)), .01, 1.4)
    save(f'crash{k}', outdoors(b, .3))

for k in (1, 2, 3):   # lá loạt xoạt
    x = leaves(.95, lambda q: (1500 * np.sin(np.pi * q ** .6) + 80, np.sin(np.pi * q ** .6) ** 1.3 + .02))
    save(f'rustle{k}', x, .7)
