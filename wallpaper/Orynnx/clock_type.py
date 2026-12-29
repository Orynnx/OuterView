"""Shape Google Sans numerals and the context-sensitive clock colon without fitting glyph boxes."""
from io import BytesIO
from pathlib import Path
from functools import lru_cache
from fontTools.ttLib import TTFont
from fontTools.pens.freetypePen import FreeTypePen
from fontTools.pens.transformPen import TransformPen
import uharfbuzz as hb
from PIL import Image

SOURCE = Path('D:/Blogs/Pounce-Personal/src/assets/fonts/google-sans/google-sans-latin-wght-normal.woff2')
WEIGHT = 570
EM = 200
WIDTH, HEIGHT = 120, 180
CENTER_X, CENTER_Y = 582, 148
OFFSETS = (-2.25, -1.25, .25, 1.25)
AOD_WIDTH = 76
SAMPLES = 3

def read_font():
    tt = TTFont(SOURCE)
    assert tt['name'].getDebugName(1) == 'Google Sans'
    assert [a.axisTag for a in tt['fvar'].axes] == ['wght']
    data = BytesIO()
    tt.flavor = None
    tt.save(data)
    font = hb.Font(hb.Face(data.getvalue()))
    font.set_variations({'wght': WEIGHT})
    return font

FONT = read_font()

@lru_cache(maxsize=1600)
def shape(text):
    buf = hb.Buffer()
    buf.add_str(text)
    buf.guess_segment_properties()
    hb.shape(FONT, buf, {'tnum': True, 'calt': True})
    return tuple((g.codepoint, p.x_advance, p.x_offset, p.y_offset)
                 for g,p in zip(buf.glyph_infos, buf.glyph_positions))

# Use actual OpenType alternates selected inside a time string, including the raised colon.
RUN = shape('0123456789:00')
GLYPHS = dict(zip('0123456789:', RUN[:11]))
assert all(g[1] * EM == WIDTH * FONT.face.upem for g in RUN if g != GLYPHS[':'])
assert GLYPHS[':'][1] * EM * 2 == WIDTH * FONT.face.upem
zero = FONT.get_glyph_extents(GLYPHS['0'][0])
MIDLINE = (zero.y_bearing + zero.height / 2) / FONT.face.upem

def raster(run, em, height, samples):
    # A single font-to-pixel transform applies to the entire run, including sidebearings.
    pen = FreeTypePen(None)
    advance = 0
    for gid, step, dx, dy in run:
        FONT.draw_glyph_with_pen(gid, TransformPen(pen,(1,0,0,1,advance+dx,dy)))
        advance += step
    s = em * samples / FONT.face.upem
    width = round(advance*s)
    baseline = (height / 2 - MIDLINE * em) * samples
    return pen.image(width=width,height=round(height*samples),
                     transform=(s,0,0,s,0,baseline)).getchannel('A')

def masks():
    return {c:raster([item],EM,HEIGHT,SAMPLES) for c,item in GLYPHS.items()}

def build_type(art):
    ink = masks()
    for c,mask in ink.items():
        glyph = mask.resize((mask.width//SAMPLES,HEIGHT), Image.Resampling.LANCZOS)
        for prefix, color in [('h','#f3f5fa'),('m','#e3e8f2')] if c != ':' else [('colon','#f3f5fa')]:
            pic = Image.new('RGBA',glyph.size,color)
            pic.putalpha(glyph)
            pic.save(art/('colon.png' if c==':' else f'{prefix}{c}.png'))
    return ink
