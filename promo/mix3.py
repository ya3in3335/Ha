# Usage: python3 mix3.py out3/vo.mp3 out.wav [--no-music]
# Procedural music bed + sound effects for promo/ad3.html, mixed under the voice-over.
import numpy as np, subprocess, sys, wave
SR = 44100; DUR = 26.0; N = int(SR * DUR)
rng = np.random.default_rng(7)
def t_(d): return np.arange(int(SR * d)) / SR
def env(n, a=.005, r=.2):
    t = np.arange(n) / SR; e = np.minimum(1, t / max(a, 1e-4)) * np.exp(-t / r); return e
def add(buf, x, at, g=1.0):
    i = int(at * SR); j = min(len(buf), i + len(x)); buf[i:j] += x[:j - i] * g
def lp(x, a):  # one-pole low-pass
    y = np.empty_like(x); s = 0.0
    for i, v in enumerate(x): s += a * (v - s); y[i] = s
    return y
def kick(): t = t_(.35); f = 45 + 110 * np.exp(-t * 28); return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 9)
def hat(): n = rng.standard_normal(int(SR * .05)); n = n - lp(n, .3); return n * env(len(n), .001, .015) * .5
def clap():
    n = rng.standard_normal(int(SR * .18)); n = n - lp(n, .12); e = env(len(n), .001, .05)
    for d in (.0, .012, .024): e[int(d * SR):] += .5 * env(len(n) - int(d * SR), .001, .01)
    return n * e * .5
def bass(f, d): t = t_(d); return np.tanh(2.2 * np.sin(2 * np.pi * f * t)) * env(len(t), .01, d * .6) * .5
def boom(): t = t_(1.2); f = 38 + 70 * np.exp(-t * 7); n = lp(rng.standard_normal(len(t)), .02); return (np.sin(2 * np.pi * np.cumsum(f) / SR) + .6 * n) * np.exp(-t * 3.2)
def whoosh(d=.45, up=True):
    n = rng.standard_normal(int(SR * d)); a = np.linspace(.02, .35, len(n)) if up else np.linspace(.35, .02, len(n))
    y = np.empty_like(n); s = 0
    for i, v in enumerate(n): s += a[i] * (v - s); y[i] = s
    return y * np.sin(np.linspace(0, np.pi, len(n))) ** 2 * 1.6
def ding(f=1318.5):
    t = t_(.9); return (np.sin(2 * np.pi * f * t) + .45 * np.sin(2 * np.pi * f * 2.01 * t) + .2 * np.sin(2 * np.pi * f * 3 * t)) * env(len(t), .002, .22) * .5
def chime(): out = np.zeros(int(SR * 1.2)); [add(out, ding(f), i * .09, .8) for i, f in enumerate((1046.5, 1318.5, 1568, 2093))]; return out
def buzz():
    t = t_(.28); x = np.sign(np.sin(2 * np.pi * 110 * t)) * .5 + np.sign(np.sin(2 * np.pi * 116 * t)) * .5
    return lp(x, .25) * env(len(t), .003, .12) * .7
def pop(): t = t_(.12); f = 900 * np.exp(-t * 30) + 250; return np.sin(2 * np.pi * np.cumsum(f) / SR) * env(len(t), .001, .04) * .7
def tick(): t = t_(.03); return np.sin(2 * np.pi * 2400 * t) * env(len(t), .0005, .006) * .5
def blip(): t = t_(.25); f = np.where(t < .12, 660, 440); return np.sin(2 * np.pi * np.cumsum(f) / SR) * env(len(t), .002, .1) * .4

music = np.zeros(N); sfx = np.zeros(N)
BPM = 112; beat = 60 / BPM
# minor riff A–F–C–G (roots), hits on 1 and the "and" of 2
roots = [55.0, 43.65, 65.41, 49.0]
b = 0
t0 = 0.0
while t0 < DUR:
    bar = int(b // 4); pos = b % 4
    drop = t0 >= 8.25            # full groove after the logo slam
    intro = 0.64 <= t0 < 4.4      # hook: kick + bass only
    pain = 4.4 <= t0 < 8.25       # tense: half-time, no hats
    ending = t0 >= 24.6
    if not ending and t0 >= .64:
        if pos in (0, 2) or (drop and pos == 3 and bar % 2): add(music, kick(), t0, .9 if drop else .7)
        if drop and pos in (1, 3): add(music, clap(), t0, .55)
        if drop or intro:
            for h in (0, .5): add(music, hat(), t0 + h * beat, .35 if h else .22)
        if pos == 0 or (pos == 2 and drop): add(music, bass(roots[bar % 4] * (1 if not pain else .94), beat * 1.6), t0, .55)
    b += 1; t0 = b * beat
# sound effects (seconds match ad3.html)
add(sfx, boom(), .06, 1.0); add(sfx, whoosh(.3), .9, .5)
add(sfx, whoosh(.5), 3.3, .6); add(sfx, ding(), 3.9, .9)
add(sfx, whoosh(.35, False), 4.35, .5)
for at in (4.88, 5.52, 6.72): add(sfx, buzz(), at, .8)
add(sfx, boom(), 7.28, .55)
add(sfx, whoosh(.4), 7.9, .6); add(sfx, boom(), 8.22, 1.0)
add(sfx, whoosh(.4), 8.6, .45)
for at in (8.72, 9.04, 9.52): add(sfx, pop(), at, .8)
add(sfx, whoosh(.4), 10.25, .45)
for at in (11.28, 11.95): add(sfx, ding(), at, .9)
add(sfx, chime(), 12.6, .8)
add(sfx, pop(), 12.36, .6); add(sfx, pop(), 12.88, .6)
add(sfx, whoosh(.4), 14.3, .45)
for i in range(6): add(sfx, tick(), 15.15 + i * .14, .8)
add(sfx, pop(), 15.72, .6); add(sfx, pop(), 16.24, .6)
add(sfx, blip(), 18.1, .8); add(sfx, chime(), 19.1, .55)
add(sfx, whoosh(.4), 19.5, .5); add(sfx, boom(), 19.74, .9)
add(sfx, pop(), 21.81, .8); add(sfx, pop(), 22.43, .7); add(sfx, ding(1568), 23.2, .6)

vo = np.frombuffer(subprocess.run(['ffmpeg', '-v', 'error', '-i', sys.argv[1], '-f', 's16le', '-ac', '1', '-ar', str(SR), '-'], capture_output=True).stdout, np.int16) / 32768
voice = np.zeros(N); add(voice, vo, 0.0)
# duck the music under speech
speaking = np.convolve(np.abs(voice) > .02, np.ones(int(SR * .15)) / (SR * .15), 'same') > 0
duck = lp(np.where(speaking, .45, 1.0).astype(float)[::32], .02).repeat(32)[:N]
mix = voice * 1.0 + (0 if "--no-music" in sys.argv else music * .22 * duck) + sfx * .32
mix *= np.minimum(1, (DUR - np.arange(N) / SR) / .6)  # fade the tail
mix = np.tanh(mix * 1.1) / np.tanh(1.1)
st = np.stack([mix, mix], 1)
with wave.open(sys.argv[2], 'wb') as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.clip(st, -1, 1) * 32767).astype(np.int16).tobytes())
print('ok')
