"""Regression checks for seams along digit junctions. Units are rear-display pixels."""
import cv2
import numpy as np

from clock_type import SAMPLES as S, masks
from crystal import Lens, glass_field, ray_offsets


def min_expansion(uv, ink):
    """Lowest directional stretch of the map p -> p + uv(p) on visible samples.

    Positivity is a sufficient local no-reversal check. The map derivative is
    affine in the spectral tap, so checking both ends bounds the five interior
    taps too. The separately sampled outer ray is tested on its own.
    """
    gx = np.gradient(uv, axis=1) * S
    gy = np.gradient(uv, axis=0) * S
    a, b = gx[...,0], gy[...,1]
    # Smallest eigenvalue of the symmetric part of I + grad(uv).
    spread = np.hypot(a-b, gx[...,1]+gy[...,0])
    return float(np.min((1+(a+b-spread)/2)[ink]))


def offset_step(uv, ink):
    """Worst adjacent-pixel change in offset, excluding the outermost 3px bevel."""
    kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (6*S+1,)*2)
    core = cv2.erode(ink.astype('uint8'), kernel).astype(bool)
    assert np.any(core)
    worst = 0.
    for axis in (0,1):
        delta = uv - np.roll(uv,S,axis)
        pair = core & np.roll(core,S,axis)
        worst = max(worst, float(np.linalg.norm(delta[pair],axis=-1).max()))
    return worst


def check_glass():
    lens = Lens()
    for char, mask in masks().items():
        a = np.asarray(mask, np.float32)/255
        inner, outer, depth, normal = glass_field(a, lens)
        assert all(np.isfinite(field).all() for field in (inner, outer, depth, normal))
        body, spectral, lip = ray_offsets(inner,outer,lens)
        # The incident light moves all taps of each surface together. The
        # derivative and thus the no-reversal bound holds at every tilt.
        for tilt in (-1,1):
            front, split, rear = ray_offsets(inner,outer,lens,tilt)
            assert np.array_equal(split,spectral)
            assert np.allclose(front-body,np.float32([-7,10])*tilt,atol=1e-5)
            assert np.allclose(rear-lip,np.float32([7,-9])*tilt,atol=1e-5)
        stretch = min(min_expansion(ray, a>.01) for ray in
                      (body-spectral,body+spectral,lip))
        step = max(offset_step(ray, a >= 254/255) for ray in (inner, body))
        # Remove the planar tilt term and measure the actual ray curvature.
        flat = ray_offsets(np.zeros_like(inner),outer,lens)[0]
        peak = np.max(np.linalg.norm((body-flat)[a>.99],axis=-1))
        # A flat image would also have no discontinuities. Require an actual bend.
        assert peak > 3, (char, 'refraction missing', peak)
        assert stretch > .10, (char, 'local reversal', stretch)
        assert step < 1, (char, 'displacement seam', step)
        print(f'{char}   {step:.3f}px    {stretch:.3f}    {peak:.2f}px')


if __name__ == '__main__':
    print('Glyph / max offset step / min stretch / peak offset')
    check_glass()
