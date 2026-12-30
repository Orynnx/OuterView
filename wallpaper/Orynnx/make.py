"""Build both the native-data MRC and the portable edition."""
from copy import deepcopy
from pathlib import Path
from xml.etree import ElementTree as ET
from zipfile import ZipFile, ZIP_DEFLATED
import os
import numpy as np
from PIL import Image, ImageFilter
from clock_type import build_type, WIDTH, HEIGHT, AOD_WIDTH, CENTER_X, CENTER_Y, OFFSETS
from layout import SHADOW_PAD, DREAM_SIZE, PAD_X, PAD_Y, glass_states
from behaviour import el, timeline, controls
from bindings import binders
from instruments import instruments, build_icons, Y0
from optics import overscan, render
from crystal import build_digits
import simulate as sim

os.chdir(Path(__file__).resolve().parent)
art=Path('art')


def portrait_assets():
    pic=Image.open(art/'fox_1.png').convert('RGBA')
    arr=np.array(pic)
    luminance=np.array(pic.convert('L'))
    ink=(luminance<82)&(arr[:,:,3]>128)
    # Preserve the exact mouth from the rendered sleeping pose at AOD size.
    ink[465:508,210:365]=luminance[465:508,210:365]<196
    outline=Image.fromarray((ink*255).astype('uint8')).filter(ImageFilter.MaxFilter(3))
    line=Image.new('RGBA',pic.size,'#929eb6')
    line.putalpha(outline)
    gold=(arr[:,:,0]>230)&(arr[:,:,2]<125)&(arr[:,:,1]>150)
    line.paste('#ffca47',(0,0,*line.size),Image.fromarray((gold*255).astype('uint8')))
    line.resize((DREAM_SIZE,DREAM_SIZE),Image.Resampling.LANCZOS).save(art/'dream.png')
    for i in range(30):
        # Only the ear tips occlude light on the clock. Keep the chin and
        # cheeks against the sheet without a floating sticker shadow.
        mask=Image.open(art/f'fox_{i}.png').getchannel('A')
        mask=mask.crop((0,0,mask.width,124)).filter(ImageFilter.GaussianBlur(6))
        fade=np.clip((120-np.arange(mask.height))/49,0,1)
        mask=Image.fromarray((np.asarray(mask)*fade[:,None]).astype('uint8'))
        shade=Image.new('RGBA',mask.size,(19,31,54,0))
        shade.putalpha(mask)
        shade.resize((240,52),Image.Resampling.LANCZOS).save(art/f'shadow_{i}.png')


def make_root(*, adjustable_rings=False):
    root=ET.Element('Widget',version='1',type='awesome',screenWidth='904',scaleByDensity='false',
                    frameRate='0',useVariableUpdater='DateTime.Minute,Battery',clearCanvas='true')
    timeline(root)
    def layer(name,x,y,w,h,**kw):
        el(root,'Image',x=x,y=Y0+'('+str(y)+')',w=w,h=h,**({'src':name+'.png'} if name else {}),**kw)
    def var(k,v):el(root,'Var',name=k,expression=v)
    layer('night',0,0,904,572)
    # Overscanned backplate. The clock's prerecorded refraction moves with the
    # sky, keeping the light inside the strokes registered to the backdrop.
    layer('sky_motion',f'{0-PAD_X}+#backDX',f'{0-PAD_Y}+#backDY',
          f'{904+2*PAD_X}',f'{572+2*PAD_Y}',alpha='255*(1-#dim)')
    # Keep the centered clock clear of the charger and a three-digit percentage.
    night_width = 70 if adjustable_rings else AOD_WIDTH
    var('digitW',f'{WIDTH}-{WIDTH-night_width}*#move')
    var('clockX',f'{CENTER_X}-{CENTER_X-452}*#move')
    var('clockY',f'{CENTER_Y}+{286-CENTER_Y}*#drop')
    var('digitH',f'#digitW*{HEIGHT/WIDTH}')
    var('shadowPad',f'#digitW*{SHADOW_PAD/WIDTH}')
    digits=[]
    for row,(prefix,key) in enumerate([('h','hour24'),('m','minute')]):
        # MAML cannot stringify the modulo operator in a string concatenation.
        for col,expr in enumerate([f'int(#{key}/10)',f'int(#{key}%10)']):
            index=2*row+col
            x=f'#clockX{OFFSETS[index]:+g}*#digitW+#glassDX'
            rect=(x,'#clockY-#digitH/2+#glassDY','#digitW','#digitH')
            digits.append((index,rect,prefix,expr,f'{row}{col}'))
            layer(None,x+'-#shadowPad','#clockY-#digitH/2-#shadowPad+#glassDY',
                  '#digitW+2*#shadowPad','#digitH+2*#shadowPad',
                  srcExp=f"'cast_'+{expr}+'.png'",alpha='255*(1-#fade)')
    layer('cast_colon',f'#clockX-#digitW/4-#shadowPad+#glassDX',f'#clockY-#digitH/2-#shadowPad+#glassDY',
          '#digitW/2+2*#shadowPad','#digitH+2*#shadowPad',alpha='255*(1-#fade)')
    colon=('#clockX-#digitW/4+#glassDX','#clockY-#digitH/2+#glassDY','#digitW/2','#digitH')
    for angle,pose in glass_states():
        # Only the opaque interior changes, so each successive light sample
        # can replace the previous one without accumulating alpha at corners.
        opacity='255*(1-#fade)'
        if angle:
            axis='#light' if angle>0 else '(0-#light)'
            opacity=f'255*min(1,max(0,{axis}-{abs(angle)-1}))'
        for index,rect,prefix,expr,suffix in digits:
            layer(None,*rect,srcExp=f"'{pose}crystal{suffix}_'+{expr}+'.png'",alpha=opacity)
        layer(pose+'separator',*colon,alpha=opacity)
    for index,rect,prefix,expr,suffix in digits:
        layer(None,*rect,srcExp=f"'{prefix}'+{expr}+'.png'",alpha='255*#fade')
    layer('colon',*colon,alpha='255*#fade')
    layer(None,'#portraitX','#portraitY-2','#portraitSize','#portraitSize*52/240',
          srcExp="'shadow_'+#faceIndex+'.png'",alpha='55*(1-#fade)')
    # The waking portrait alone carries live affine transforms. Pivot is in
    # the 442 px element's own coordinates (its centre); rotation is clockwise
    # in degrees as implemented by MAML's Canvas matrix. The AOD line art stays
    # untransformed and strictly centred.
    live_pose=dict(srcExp="'fox_'+#faceIndex+'.png'",rotation='#portraitAngle',
                   scaleX='#portraitScaleX',scaleY='#portraitScaleY',pivotX='221',pivotY='221')
    for img,op,extra in [(None,'1-#trace',live_pose),('dream','#trace',{})]:
        layer(img,'#portraitX','#portraitY','#portraitSize','#portraitSize',alpha=f'255*({op})',**extra)
    instruments(root, adjustable_rings=adjustable_rings)
    controls(root)
    return root


def assets():
    yield from ('sky','sky_motion','night','dream','colon','cast_colon','bolt_day','bolt_night','walk')
    for i in range(30):
        yield f'fox_{i}'
        yield f'shadow_{i}'
    for n in range(10):
        yield from (f'cast_{n}',f'h{n}',f'm{n}')
    for _,pose in glass_states():
        yield pose+'separator'
        for n in range(10):
            for slot in ('00','01','10','11'):
                yield f'{pose}crystal{slot}_{n}'


def pack(root,path):
    path.parent.mkdir(exist_ok=True)
    ET.indent(root)
    manifest=path.with_name('manifest.xml')
    ET.ElementTree(root).write(manifest,encoding='utf-8',xml_declaration=True)
    # Compose the two gallery images before packaging. Demo readings live
    # only in these images. The live manifest waits for the actual data source.
    saved=sim.v.copy()
    sim.load(root,{s+'.png':Image.open(art/(s+'.png')).convert('RGBA') for s in assets()})
    # Gallery samples with weather/steps belong only to the packaged preview.
    # Restore an upright, neutral state before rendering either static image.
    if root.find('VariableBinders/BroadcastBinder') is not None:sim.example_data()
    sim.frame().save(path.with_name('preview.png'))
    sim.switch('enterAod')
    sim.tick(850)
    sim.frame().save(path.with_name('aod.png'))
    sim.v.update(saved)
    with ZipFile(path,'w',ZIP_DEFLATED) as z:
        z.write(manifest,'manifest.xml')
        z.write(path.with_name('preview.png'),'preview/preview_light.png')
        z.write(path.with_name('aod.png'),'preview/preview_dark.png')
        for name in ['Glasmio-LICENSE.txt','NOTICE.txt']:z.write(name)
        for stem in assets():z.write(art/(stem+'.png'),stem+'.png')
    print(path,'bytes',path.stat().st_size)


def assemble():
    """Repackage existing art after MAML-only changes."""
    build_icons(art)
    portrait_assets()
    overscan(art)
    main=make_root()
    integration=Path('integration')
    integration.mkdir(exist_ok=True)
    data=deepcopy(main)
    native=binders()
    ET.indent(native)
    ET.ElementTree(native).write(integration/'VariableBinders.xml',encoding='utf-8',xml_declaration=True)
    data.insert(0,native)
    pack(data,sim.package)


if __name__=='__main__':
    render(art)
    build_digits(art,build_type(art))
    assemble()
