# Cắt và trộn tiếng cây đổ từ bản thu thật trong tools/sounds_src (nguồn: CREDITS.md).
# Chạy: python tools/sounds.py [thư mục ra]. Cần numpy, scipy, ffmpeg.
import os, subprocess, sys
import numpy as np
from scipy.signal import butter, sosfiltfilt
SR = 44100
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, '../src/main/resources/assets/swifttimber/sounds/tree')
rng = np.random.default_rng(26)

def load(name):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', f'{HERE}/sounds_src/{name}', '-ac', '1', '-ar', str(SR), '-f', 'f32le', '-'],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, '<f4').astype(float)
def filt(x, f, kind): return sosfiltfilt(butter(2, f, kind, fs=SR, output='sos'), x)
def cut(x, a, b, fin=.005, fout=.08):
    y = x[int(a * SR):int(b * SR)].copy(); i, o = int(fin * SR), int(fout * SR)
    y[:i] *= np.linspace(0, 1, i); y[-o:] *= np.linspace(1, 0, o) ** 1.5
    return y
def speed(x, r): return np.interp(np.arange(0, len(x) - 1, r), np.arange(len(x)), x)   # nhanh/chậm kèm cao/trầm, như băng từ
def norm(x): return x / np.max(np.abs(x))
def mix(sec, *parts):
    out = np.zeros(int(sec * SR))
    for x, at, gain in parts:
        i = int(at * SR); m = min(len(x), len(out) - i); out[i:i + m] += x[:m] * gain
    return out
def save(name, x, peak=.92, fade=.05):
    x = norm(np.tanh(norm(x) * 1.2)) * peak; o = int(fade * SR); x[-o:] *= np.linspace(1, 0, o)
    os.makedirs(OUT, exist_ok=True)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'f32le', '-ar', str(SR), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '5',
                    '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', f'{OUT}/{name}.ogg'], input=x.astype('<f4').tobytes(), check=True)

fall = load('tree_falling.ogg'); creak = filt(load('sounds_tree_creak.flac'), 180, 'high')
leaves = [load('sounds_leaves_01.flac'), load('sounds_leaves_02.flac')]
# Bản thu: 0,10-0,72 s thớ gỗ nứt; 0,72-1,30 s tán ập xuống; 1,305 s chạm đất; sau đó cành lá lắng dần.
crack = cut(fall, .10, .80, .004, .25); snap = cut(fall, .43, .80, .002, .22)
rush = cut(fall, .72, 1.31, .30, .02); hit = cut(fall, 1.305, 4.10, .001, .8)

for k, r in enumerate((1.0, .92, 1.08), 1):       # gốc nứt: tiếng gãy to trước, tiếng nứt nhỏ theo sau
    save(f'crack{k}', mix(1.35, (norm(speed(snap, r)), 0, 1.0), (norm(speed(crack, r * .97)), .10, .8)))
save('creak1', norm(cut(creak, .18, 1.90, .02, .15)))
save('creak2', norm(speed(cut(creak, .18, 1.90, .02, .15), .88)))

for k, r in enumerate((1.0, .94), 1):              # tán rẽ gió: lá xào xạc to dần rồi hòa vào đoạn ập xuống của bản thu
    L = 1.7; lv = norm(leaves[k - 1]); swell = np.zeros(int(L * SR)); m = min(len(lv), len(swell)); swell[-m:] = lv[-m:]
    lv2 = norm(leaves[k % 2]); m = min(len(lv2), len(swell)); swell[:m] += .7 * lv2[:m]
    swell *= np.linspace(0, 1, len(swell)) ** 1.8
    rs = norm(speed(rush, r)); save(f'whoosh{k}', mix(L, (norm(swell), 0, .55), (rs, L - len(rs) / SR, 1.0)), .85, .02)

for k, r in enumerate((1.0, .93, 1.06), 1):        # chạm đất: bản thu, thêm độ nặng ở dải trầm (nhiễu, không có nốt) và lá phủ xuống
    n = int(.5 * SR); t = np.arange(n) / SR
    weight = norm(filt(rng.normal(size=n), [35, 130], 'band')) * np.exp(-t / .11) * np.minimum(1, t / .004)
    lv = norm(speed(leaves[k % 2], .92)); lv = lv * np.exp(-np.arange(len(lv)) / SR / .9)
    save(f'crash{k}', mix(2.9, (norm(speed(hit, r)), 0, 1.0), (weight, 0, .55), (lv, .04, .35)), .95, .3)

for k, (i, a, b) in enumerate(((0, .10, 1.05), (1, .0, .95), (0, .95, 2.0)), 1):   # lá loạt xoạt
    save(f'rustle{k}', cut(leaves[i], a, b, .03, .3), .8)
