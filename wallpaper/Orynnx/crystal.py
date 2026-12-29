"""Offline glass for the five time glyphs.

NativeGlassRefraction / NativeGlassEdges (Glasmio 0.1.0) adapted to arbitrary
glyph outlines. Distances and displacements below are in 904 x 572 screen px.
The font mask is only used as coverage. Never smooth the displayed outline.
"""
from dataclasses import dataclass

import cv2
import numpy as np
from PIL import Image, ImageFilter

from clock_type import SAMPLES as S, CENTER_X, CENTER_Y, OFFSETS, HEIGHT, WIDTH
from layout import SHADOW_PAD, LIGHT_STEPS, glass_states

cv2.setNumThreads(3)


def sat(x):
    return np.clip(x, 0, 1)


def smooth(x):
    x = sat(x)
    return x*x*(3 - 2*x)


def blur(field, radius):
    return cv2.GaussianBlur(field, (0, 0), S*radius)


@dataclass(frozen=True)
class Lens:
    depth: float = 15.
    strength: float = 14.
    radius: float = 4.6
    ior: float = 1.48
    dispersion: float = .08


def potential(d, height, amount):
    """Primitive of the circular glass displacement, continued across the edge.

    Its derivative inside the shape is amount * (1 - sqrt(u*(2-u))).
    Smooth this scalar BEFORE differentiating. Opposing sides of a stem then
    cancel at the centre instead of choosing one edge and reversing direction.
    """
    u = sat(np.abs(d)/height)
    arc = .5*(np.arccos(1-u) - (1-u)*np.sqrt(u*(2-u)))
    return np.sign(d)*amount*height*(u-arc)


def bend(d, height, amount, radius):
    surface = blur(potential(d, height, amount), radius)
    # Gradient per screen pixel; its length encodes the local lens slope.
    # Normalising here would recreate a discontinuity at every stroke join.
    gy, gx = np.gradient(surface, 1/S)
    return np.stack((gx,gy), axis=-1)


def glass_field(alpha, lens):
    """Continuous front and back slopes plus the polished surface normal."""
    pad = int(np.ceil(4*S*lens.radius))
    crop = np.s_[pad:-pad, pad:-pad]
    inside = np.pad((alpha >= .5).astype('uint8'), pad)

    def edt(mask):
        return cv2.distanceTransform(mask, cv2.DIST_L2, cv2.DIST_MASK_PRECISE)

    distance = edt(inside) - edt(1-inside)
    d = (distance - .5*np.sign(distance))/S
    inner = bend(d, lens.depth, lens.strength, lens.radius)[crop]
    outer = bend(d, 6., -6.5, 2.4)[crop]
    depth = blur(d, .66)[crop]
    gy, gx = np.gradient(blur(depth, 1.18), 1/S)
    return inner, outer, depth, np.stack((gx, gy), axis=-1)


def ray_offsets(inner, outer, lens, tilt=0.):
    """Project the curved entry surface through a flat glass / air interface.

    Glasmio's smooth arc determines the slope of the crown. Snell's law at
    both faces bounds magnification without a sharp change at a stroke join.
    Tilt translates the two projections in opposite directions. This keeps
    the derivative of each ray independent of animation phase.
    """
    h, w = inner.shape[:2]
    yy, xx = np.mgrid[:h,:w].astype('float32')
    u, v = (xx+.5-w/2)/S, (yy+.5-h/2)/S
    n = inner/8.5
    s2 = np.sum(n*n, axis=-1)
    eta = 1/lens.ior
    nz = np.sqrt(1-s2)
    refract = np.sqrt(1-s2*eta**2) - eta*nz
    # Travel to the rear plane, then from the rear plane to the print.
    thickness = (5.4+1.15*nz)/(eta+refract*nz)
    gap = 5.15/eta/np.sqrt(1-s2*(refract/eta)**2)
    shift = n*(1.48*refract*(thickness+gap))[...,None]
    cross = ((xx+.5)*2/w-1)*((yy+.5)*2/h-1)
    spectral = shift*(lens.dispersion+.086*cross)[...,None]
    base = np.stack((7.9-.07*u+.06*v-7*tilt,15-.068*v-.042*u+10*tilt),-1)
    lip = np.stack((-10-.09*v+7*tilt,-28+.075*u-9*tilt),-1)
    return base+shift, spectral, lip+outer


def rise(t):
    return .5+.5*np.tanh(t)


def bell(t):
    return np.exp(-t*t)


def mix(a, b, amount):
    return a+(b-a)*amount[...,None]


def shade(sky, field, lens, left, top, tilt):
    """One incident angle. The backplate supplies both colour and edge detail."""
    inner, outer, d, normal = field
    gx, gy = normal[...,0], normal[...,1]
    h, w = d.shape
    yy, xx = np.mgrid[:h,:w].astype('float32')
    x = left + (xx+.5)/S - .5
    y = top + (yy+.5)/S - .5

    def sample(offset):
        return cv2.remap(sky, x+offset[...,0], y+offset[...,1],
                         cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT_101)

    # The same spectral weights as Glasmio's seven-tap opaque backdrop.
    beam, spread, lip = ray_offsets(inner, outer, lens, tilt)
    r,o,yellow,g,c,b,purple = [sample(beam+spread*(f/3)) for f in (3,2,1,0,-1,-2,-3)]
    ray = np.stack(((3*r[...,0]+2*o[...,0]+yellow[...,0])/6,
                    (o[...,1]+2*yellow[...,1]+3*g[...,1]+2*c[...,1]+b[...,1])/9,
                    (c[...,2]+2*b[...,2]+3*purple[...,2])/6), axis=-1)
    face = mix(ray, sample(lip), .89*smooth((5.3-d)/5.12))
    lum = np.mean(face, axis=2, keepdims=True)
    face = lum+(face-lum)*1.20

    # Project a single broad key and its reflected fill on all five glyphs.
    # Key direction and reflected fold travel together under user input.
    p = (x-CENTER_X)/300
    angle = .66-.36*p+.79*tilt
    key = gx*np.sin(angle)+gy*np.cos(angle)
    tangent = gx*np.cos(angle)-gy*np.sin(angle)
    thin = rise((d-3.35)/2.22)
    lift = (.255+.088*rise((144-y-42*p)/61))*(.45+.55*thin)
    face = mix(face, np.float32([244,249,255])/255, lift)
    face *= (1-.20*bell((d-1.65)/1.8)*rise((.34-key)/.33))[...,None]

    # An angular edge mask leaves unlit sections clear. Normal length falls
    # at vertices and T junctions, so highlights cannot pinch to a hard V.
    direct = sat((np.abs(key)-.42)/.51)*sat(1-(d-.86)/1.10)
    diffuse = sat((np.abs(key)-.66)/.345)*bell((d-1.26)/2.9)
    floor = rise((.18*p-tangent-.53)/.31)*rise((6.7-d)/1.65)
    side = (.54+.42*key-.22*tangent)*rise((d-1.85)/1.07)*rise((8.8-d)/3.)
    projected = x+y*.36-tilt*192
    window = bell((projected-480)/61)*.29+bell((projected-709)/75)*.20
    reflected = bell((d-4.65)/3.05)*.38*rise((tangent-.12)/.43)
    # Keep the key side bright, but let the unlit return lose its silver rim.
    specular = direct*(.69+.31*rise((key-.34)/.26))
    specular += diffuse*.42+floor*.215+.12*bell(d/1.01)
    specular += side*.15+window*.59+reflected*.32
    return mix(face, 1., sat(specular))


def rgba(color, opacity):
    h,w = opacity.shape
    out = np.dstack((sat(color),sat(opacity)))
    return Image.fromarray((out*255+.5).astype('uint8')).resize((w//S,h//S),Image.Resampling.LANCZOS)


def cast_shadow(mask):
    pad = SHADOW_PAD
    mask = mask.resize((mask.width//S,mask.height//S),Image.Resampling.LANCZOS)
    shadow = Image.new('RGBA',(mask.width+2*pad,mask.height+2*pad))
    # A contact shadow, a softer penumbra and a little light on the far side.
    for radius,dx,dy,opacity,rgb in [(6,2,6,.18,(15,25,52)),(1.65,1,2,.24,(13,18,38)),
                                    (1.6,1,5,.07,(234,245,255))]:
        coverage = Image.new('L',shadow.size)
        coverage.paste(mask,(pad+dx,pad+dy))
        layer = Image.new('RGBA',shadow.size,(*rgb,0))
        layer.putalpha(coverage.filter(ImageFilter.GaussianBlur(radius)).point(lambda n:n*opacity))
        shadow.alpha_composite(layer)
    return shadow


def build_digits(art, masks, lens=Lens()):
    sky = np.asarray(Image.open(art/'sky.png').convert('RGB'),np.float32)/255
    sky = cv2.GaussianBlur(sky,(0,0),.85)
    for char,mask in masks.items():
        alpha = np.asarray(mask,np.float32)/255
        field = glass_field(alpha,lens)
        cast_shadow(mask).save(art/('cast_colon.png' if char==':' else f'cast_{char}.png'))
        offsets = OFFSETS if char != ':' else (-.25,)
        for index,offset in enumerate(offsets):
            name = 'separator' if char == ':' else f'crystal{index//2}{index%2}_{char}'
            for step, prefix in glass_states():
                face = shade(sky,field,lens,CENTER_X+offset*WIDTH,CENTER_Y-HEIGHT/2,step/LIGHT_STEPS)
                pic = rgba(face,alpha)
                if not step:
                    # Ink coverage belongs to the neutral layer alone. A second
                    # partially transparent outline would make the type breathe.
                    solid = pic.getchannel('A').point(lambda n:255 if n==255 else 0)
                else:
                    pic.putalpha(solid)
                pic.save(art/f'{prefix}{name}.png')
        print('Glass', char, flush=True)

