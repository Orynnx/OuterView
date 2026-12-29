"""Compare packaged clock masks with a separate FreeType rendering from the blog font."""
from io import BytesIO
import freetype
from PIL import Image, ImageChops, ImageStat
from fontTools.ttLib import TTFont
from clock_type import GLYPHS, SOURCE, WEIGHT, shape
from layout import glass_states, LIGHT_STEPS


def check_type(images, root, state, update, ev):
    tt = TTFont(SOURCE)
    tt.flavor = None
    raw = BytesIO()
    tt.save(raw)
    face = freetype.Face.from_bytes(raw.getvalue())
    assert face.family_name == b'Google Sans'
    face.set_var_design_coords([WEIGHT])
    face.set_pixel_sizes(0, 600)
    peak = 0.
    for char, (gid, advance, _, _) in GLYPHS.items():
        # FreeType loads the original glyph ID directly, without the path renderer in clock_type.
        face.load_glyph(gid, freetype.FT_LOAD_RENDER | freetype.FT_LOAD_NO_HINTING)
        slot = face.glyph
        bmp = slot.bitmap
        original = Image.frombytes('L', (bmp.width,bmp.rows), bytes(bmp.buffer))
        width = round(slot.advance.x / 64)
        assert width == round(advance * 600 / face.units_per_EM)
        reference = Image.new('L', (width,540))
        reference.paste(original,(slot.bitmap_left,485-slot.bitmap_top))
        reference = reference.resize((width//3,180),Image.Resampling.LANCZOS)
        if char == ':':
            files = ['colon.png','separator.png']
        else:
            files = [k+char+'.png' for k in ('h','m','crystal00_','crystal01_','crystal10_','crystal11_')]
        mask = images[files[0]].getchannel('A')
        for name in files:
            assert images[name].size == reference.size
            assert mask.tobytes() == images[name].getchannel('A').tobytes(), name
        solid = mask.point(lambda n:255 if n==255 else 0)
        for base in files[1 if char==':' else 2:]:
            for step,prefix in glass_states():
                if not step:continue
                pic=images[prefix+base]
                assert pic.size == reference.size
                assert pic.getchannel('A').tobytes()==solid.tobytes(), prefix+base
        delta = ImageStat.Stat(ImageChops.difference(reference, mask)).mean[0]
        assert delta < 1, (char,delta)
        peak = max(peak,delta)
    for minute in range(1440):
        label = f'{minute//60:02}:{minute%60:02}'
        assert shape(label) == tuple(GLYPHS[ch] for ch in label),label
    saved = state.copy()
    parts = [node for node in root.findall('Image')
             if node.get('src')=='colon.png' or node.get('src','').endswith('separator.png')
             or node.get('srcExp','').startswith(("'h'", "'m'")) or 'crystal' in node.get('srcExp','')]
    assert len(parts)==5*(2+2*LIGHT_STEPS)
    # Test MAML's layout before pixel rounding, including every millisecond of the longer direction.
    for ms in range(681):
        state.update(start=10000,time_sys=10000+ms,aod=1,direction=1,origin=0)
        update()
        for node in parts:
            src = node.get('src') or ev(node.get('srcExp'))
            width,height = images[src].size
            assert abs(ev(node.get('w'))/width-ev(node.get('h'))/height)<1e-8,(ms,src)
    state.update(saved)
    print(f'PASS {face.family_name.decode()} {tt["name"].getDebugName(5)} / tnum & calt / 1440 shaped strings / 681 scales / max per-glyph alpha MAE {peak:.3f} of 255')
