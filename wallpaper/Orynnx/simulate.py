"""Desktop simulation of only the MAML subset emitted by this package."""
import ast
from functools import lru_cache
from pathlib import Path
import io, math, operator, os, re, zipfile
import numpy as np
from xml.etree import ElementTree as ET
from PIL import Image, ImageChops, ImageDraw, ImageFont
from layout import CANVAS, APERTURE, LENS_X, LENS_Y

os.chdir(Path(__file__).resolve().parent)
package=Path('Orynnx-StarNap.mrc')
root=None
images={}

v=dict(battery_level=82,battery_state=0,view_height=572,hour24=20,minute=8,time_sys=44000800,
       ovBatteryStatus=0,ovStepRows=0,ovSteps=0,ovGoal=0,ovWeatherRows=0,ovTemperature='',
       ovDescription='',ovGravityX=0,ovGravityY=0,ovGravityZ=0,
       touch_x=0,touch_y=0,touch_begin_x=0,touch_begin_y=0,touch_begin_time=0)
timers=[]
pressed=None
fps=12
sensor_enabled=False


def add(a,b):
    if isinstance(a,str) or isinstance(b,str):
        def string(t):return str(int(t)) if isinstance(t,float) and t.is_integer() else str(t)
        return string(a)+string(b)
    return a+b


FUN={'sin':math.sin,'cos':math.cos,'abs':abs,'eq':lambda a,b:int(a==b),
     'lt':lambda a,b:int(a<b),'inv':lambda a:int(not a),'min':min,'max':max,'int':int,
     'strMatches':lambda a,b:int(bool(re.fullmatch(b,a or ''))),
     'strIsEmpty':lambda a:int(not a),'len':lambda a:len(a or '')}
OPS={ast.Add:add,ast.Mult:operator.mul,ast.Sub:operator.sub,ast.Div:operator.truediv,ast.Mod:operator.mod}


def calc(n):
    if isinstance(n,ast.UnaryOp) and isinstance(n.op,ast.USub):return -calc(n.operand)
    if isinstance(n,ast.Constant):return n.value
    if isinstance(n,ast.Name):return v[n.id]
    if isinstance(n,ast.BinOp):return OPS[type(n.op)](calc(n.left),calc(n.right))
    if isinstance(n,ast.Call):
        if n.func.id=='ifelse':
            for k in range(0,len(n.args)-1,2):
                if calc(n.args[k]):return calc(n.args[k+1])
            return calc(n.args[-1])
        return FUN[n.func.id](*(calc(k) for k in n.args))
    raise ValueError(n)


@lru_cache(None)
def parse(s):
    return ast.parse(s.replace('#','').replace('@','').replace('not(','inv('),mode='eval').body


def ev(s):return calc(parse(s))


def fire(t):
    global fps, sensor_enabled
    if t is None or not ev(t.get('condition','1')):return
    for cmd in t:
        if not ev(cmd.get('condition','1')):continue
        if cmd.tag=='VariableCommand':
            v[cmd.get('name')]=ev(cmd.get('expression'))
        elif cmd.tag=='FrameRateCommand':
            delay=int(cmd.get('delay','0'))
            if delay:timers.append((v['time_sys']+delay,cmd))
            else:fps=int(cmd.get('rate'))
        elif cmd.tag=='SensorCommand':
            binder=root.find(f"VariableBinders/SensorBinder[@name='{cmd.get('target')}']")
            if binder is not None:
                sensor_enabled=cmd.get('command')=='turnOn'
        else:raise AssertionError(cmd.tag)


def update(init=False):
    global fps
    for a in root.findall('Var'):
        if init or not a.get('const'):
            name=a.get('name')
            before=v.get(name)
            val=v[name]=ev(a.get('expression'))
            if not init and len(a) and abs(before-val)>=1:
                fire(a.find('Trigger'))
    for time,c in list(timers):
        if time<=v['time_sys']:
            timers.remove((time,c))
            if ev(c.get('delayCondition','1')):fps=int(c.get('rate'))


def load(tree,pictures):
    global root, fps, pressed, sensor_enabled
    root=tree
    images.clear()
    images.update(pictures)
    icon.cache_clear()
    timers.clear()
    fps=12
    sensor_enabled=tree.find("VariableBinders/SensorBinder[@name='gravitySource']") is not None
    pressed=None
    update(True)


def load_package(path=package):
    with zipfile.ZipFile(path) as z:
        assert z.testzip() is None
        load(ET.fromstring(z.read('manifest.xml')),
             {n:Image.open(io.BytesIO(z.read(n))).convert('RGBA') for n in z.namelist()
              if n.endswith('.png') and '/' not in n})


def example_data():
    v.update(ovStepRows=1,ovSteps=6451,ovGoal=8000,ovWeatherRows=1,ovTemperature='14℃',ovDescription='多云')
    # Upright, still phone: the zero-tilt reference used by both live previews.
    v.update(ovGravityX=0,ovGravityY=9.81,ovGravityZ=0)


def switch(action):
    global pressed
    update()
    t=root.find(f"ExternalCommands/Trigger[@action='{action}']")
    assert t is not None
    fire(t)
    if action in ('enterAod','pause'):pressed=None
    update()


def tick(ms):
    v['time_sys']+=ms
    update()


def touch(action,x,y):
    global pressed
    v.update(touch_x=x,touch_y=y)
    def inside(node):
        l,t,w,h=[ev(node.get(k)) for k in 'xywh']
        assert 0<=l<l+w<=904 and 0<=t<t+h<=572
        return l<=x<l+w and t<=y<t+h
    if action=='down':
        v.update(touch_begin_x=x,touch_begin_y=y,touch_begin_time=v['time_sys'])
        hits=[a for a in root.findall('Button') if ev(a.get('visibility')) and inside(a)]
        assert len(hits)<=1
        pressed=hits[0] if hits else None
    if pressed is not None:
        if action=='up' and not inside(pressed):action='cancel'
        fire(pressed.find(f"Triggers/Trigger[@action='{action}']"))
        if action in ('up','cancel'):pressed=None
    update()


def tap(x,y):
    touch('down',x,y)
    touch('up',x,y)


@lru_cache(20)
def holes_mask(extra=0):
    k=4
    mask=Image.new('L',tuple(s*k for s in CANVAS))
    for cy in LENS_Y:
        r=APERTURE+extra
        bounds=(LENS_X-r,cy-r,LENS_X+r,cy+r)
        ImageDraw.Draw(mask).ellipse(tuple(a*k for a in bounds),255)
    return mask.resize(CANVAS,Image.Resampling.LANCZOS)


holes=holes_mask()


@lru_cache(256)
def stroke(diameter,weight,start,sweep,colour):
    k=4
    pad=6
    d=int(diameter)
    im=Image.new('RGBA',((d+2*pad)*k,)*2)
    draw=ImageDraw.Draw(im)
    w=round(weight*k)
    r=d*k/2
    o=(pad+d/2)*k
    b=pad*k-w/2
    draw.arc((b,b,2*o-b,2*o-b),start,start+sweep,colour,width=w)
    for a in (start,start+sweep):
        x=o+r*math.cos(math.radians(a))
        y=o+r*math.sin(math.radians(a))
        draw.ellipse((x-w/2,y-w/2,x+w/2,y+w/2),colour)
    return im.resize((d+2*pad,)*2,Image.Resampling.LANCZOS)


@lru_cache(16)
def font(size,bold):
    return ImageFont.truetype('C:/Windows/Fonts/'+('msyhbd.ttc' if bold else 'msyh.ttc'),size)


@lru_cache(80)
def icon(src,w,h):
    pic=images[src]
    if pic.size!=(w,h):pic=pic.resize((w,h),Image.Resampling.LANCZOS)
    return pic


def text_label(a):
    if a.tag=='Text':return str(ev(a.get('textExp')))
    return {'M月d日  EEE':'12月29日  周二','MM.dd  EEE':'12.29  周二'}[a.get('format')]


def frame(hardware=False,verify=True,guard=0):
    update()
    holes=holes_mask(guard)
    out=Image.new('RGB',CANVAS)
    digits=Image.new('L',CANVAS)
    for a in root:
        if a.tag not in ('Image','Text','DateTime','Arc'):continue
        if not ev(a.get('visibility','1')):continue
        alpha=round(ev(a.get('alpha','255')))
        if alpha<=0:continue
        assert alpha<=255
        x,y=[round(ev(a.get(k))) for k in 'xy']
        if a.tag in ('Text','DateTime'):
            label=text_label(a)
            pen=ImageDraw.Draw(out,'RGBA')
            rgb=tuple(bytes.fromhex(a.get('color')[3:]))
            tf=font(int(a.get('size')),a.get('bold')=='true')
            align={'right':'rm','center':'mm','left':'lm'}[a.get('align','left')]
            box=pen.textbbox((x,y),label,font=tf,anchor=align)
            if verify:
                assert box[0]>=0 and box[2]<=904 and box[1]>=0 and box[3]<=572, (label,box)
                assert holes.crop(box).getextrema()[1]<64,(label,box)
            pen.text((x,y),label,anchor=align,font=tf,fill=rgb+(alpha,))
            continue
        w,h=[round(ev(a.get(k))) for k in 'wh']
        if a.tag=='Arc':
            assert w==h
            sweep=ev(a.get('sweep'))
            if sweep<=0:continue
            rgb=tuple(bytes.fromhex(a.get('strokeColor')[3:]))
            pic=stroke(w,ev(a.get('weight')),round(ev(a.get('startAngle')),2),round(sweep,2),rgb)
            x-=pic.width//2
            y-=pic.height//2
            src='arc'
        else:
            src=a.get('src') or ev(a.get('srcExp'))
            pic=icon(src,w,h)
        # MAML AnimatedScreenElement applies clockwise rotation and scale about
        # pivotX/pivotY expressed in the element's own pixel coordinates. Only
        # the waking portrait uses it. Reproduce the inverse affine here so
        # desktop samples and the preview video include the live touch response.
        rotation=ev(a.get('rotation','0'))
        scale_x=ev(a.get('scaleX','1'))
        scale_y=ev(a.get('scaleY','1'))
        origin=(x,y)
        if a.tag=='Image' and (abs(rotation)>1e-9 or abs(scale_x-1)>1e-9 or abs(scale_y-1)>1e-9):
            px,py=ev(a.get('pivotX','0')),ev(a.get('pivotY','0'))
            angle=math.radians(rotation)
            cs,sn=math.cos(angle),math.sin(angle)
            inv=(cs/scale_x,sn/scale_x,px-(cs/scale_x)*(x+px)-(sn/scale_x)*(y+py),
                 -sn/scale_y,cs/scale_y,py-(-sn/scale_y)*(x+px)-(cs/scale_y)*(y+py))
            # BICUBIC on transparent straight-alpha pixels needs premultiplied
            # filtering to avoid dark fringes at soft edges.
            rgba=np.asarray(pic,dtype=np.float32)
            rgba[:,:,:3]*=rgba[:,:,3:4]/255
            premul=Image.fromarray(np.clip(rgba+.5,0,255).astype('uint8'),'RGBA')
            warped=premul.transform(CANVAS,Image.Transform.AFFINE,inv,resample=Image.Resampling.BICUBIC)
            arr=np.asarray(warped,dtype=np.float32)
            aa=arr[:,:,3:4]
            arr[:,:,:3]=np.divide(arr[:,:,:3]*255,aa,out=np.zeros_like(arr[:,:,:3]),where=aa>0)
            pic=Image.fromarray(np.clip(arr+.5,0,255).astype('uint8'),'RGBA')
            origin=(0,0)
            w,h=CANVAS
        mask=pic.getchannel('A')
        if alpha!=255:mask=mask.point(lambda i:i*alpha/255)
        if verify and src not in ('sky.png','sky_motion.png','night.png') and not src.startswith(('shadow_','cast_')):
            here=Image.new('L',out.size)
            here.paste(mask,origin)
            assert ImageChops.multiply(holes,here).getextrema()[1]<16, (src,x,y,v['progress'])
            if src.startswith(('crystal','h','m')) or src in ('colon.png','separator.png'):
                digits=ImageChops.lighter(digits,here)
            if src.startswith(('fox','dream')):
                overlap=ImageChops.multiply(digits,here).point(lambda n:255 if n>20 else 0).getbbox()
                if overlap:assert src.startswith('fox_') and overlap[1]>=185 and overlap[3]<=260,(v['progress'],src,overlap)
        out.paste(pic,origin,mask)
    if hardware:out.paste((0,0,0),(0,0,*CANVAS),holes)
    return out
