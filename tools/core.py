import numpy as np, math
# ---- features: identical logic must be ported to Kotlin ----
def box_resize(m, th, tw):
    h, w = m.shape
    out = np.zeros((th, tw), np.float32)
    for i in range(th):
        y0 = (i * h) // th; y1 = max(y0 + 1, -((-(i + 1) * h) // th))
        for j in range(tw):
            x0 = (j * w) // tw; x1 = max(x0 + 1, -((-(j + 1) * w) // tw))
            out[i, j] = m[y0:y1, x0:x1].mean()
    return out
def feat(mask):  # mask: 2D uint8 0/1 tight bbox
    h, w = mask.shape
    s = 14.0 / max(h, w)
    tw = max(1, int(round(w * s))); th = max(1, int(round(h * s)))
    r = box_resize(mask.astype(np.float32), th, tw)
    c = np.zeros((16, 16), np.float32)
    oy = (16 - th) // 2; ox = (16 - tw) // 2
    c[oy:oy + th, ox:ox + tw] = r
    asp = min(w / h, 2.0) / 2.0
    return np.concatenate([c.ravel(), [asp]]).astype(np.float32)
