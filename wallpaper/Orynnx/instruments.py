"""Camera-edge gauges. The MRC contains no black aperture or glass lens rings."""
from PIL import Image, ImageDraw
from behaviour import el
from layout import MID, LENS_X, LENS_Y, RADIUS, ARC_SWEEP, CHARGE_ANGLE, WALK_ANGLE, POWER_X

Y0='(#view_height-572)/2+'
INK='#FFF2F3FD'
PAPER='#FFD9E2F0'


def build_icons(art):
    k=6
    for theme,color in [('day','#ffcb63'),('night','#ffcb63')]:
        im=Image.new('RGBA',(k*16,k*22))
        draw=ImageDraw.Draw(im)
        draw.polygon([(x*k,y*k) for x,y in [(10,0),(1,12),(7,12),(5,22),(15,9),(9,9),(12,0)]],fill=color)
        im.resize((16,22),Image.Resampling.LANCZOS).save(art/f'bolt_{theme}.png')
    im=Image.new('RGBA',(k*32,k*32))
    # Twin shoeprints, with the heel separated from each sole.
    for angle,x,y in [(12,1,2),(-12,17,9)]:
        tile=Image.new('RGBA',(k*14,k*22))
        draw=ImageDraw.Draw(tile)
        draw.ellipse((2*k,0,12*k,14*k),'#f2f3fd')
        draw.rounded_rectangle((3*k,6*k,11*k,14*k),k,'#f2f3fd')
        draw.rounded_rectangle((3*k,16*k,11*k,22*k),2*k,'#f2f3fd')
        im.alpha_composite(tile.rotate(angle,resample=Image.Resampling.BICUBIC),(x*k,y*k))
    im.resize((32,32),Image.Resampling.LANCZOS).save(art/'walk.png')


def instruments(root, *, adjustable_rings=False):
    # Fitted centres on the 904x572 system preview. The case lip varies by accessory.
    x, ys, diameter, power_x = LENS_X, LENS_Y, RADIUS*2, POWER_X
    sweep_max, charge_start, walk_start = ARC_SWEEP, CHARGE_ANGLE, WALK_ANGLE
    if adjustable_rings:
        el(root,'Var',name='cfgRing',expression='2',const='true')
        x, ys = 146, (147,425)
        diameter = '296+8*min(4,max(0,#cfgRing))'
        sweep_max, charge_start, walk_start = 84,-42,-42
        power_x = 256

    def arc(idx,angle,sweep,color,opacity,weight,visibility):
        el(root,'Arc',x=x,y=Y0+str(ys[idx]),w=diameter,h=diameter,
           startAngle=angle,sweep=sweep,weight=4 if adjustable_rings else weight,cap='round',strokeColor=color,
           alpha=opacity,visibility=visibility)

    # Both arcs have open ends at the narrowest part of the glass. At 100%
    # they remain clear of the percentage, even with the charging indicator.
    el(root,'Var',name='level',expression='min(100,max(0,int(#battery_level)))')
    el(root,'Var',name='batterySweep',expression=f'{sweep_max}*#level/100')
    el(root,'Var',name='walkSweep',expression=f'{sweep_max}*min(1,max(0,#ovSteps)/max(1,#ovGoal))')
    goal='#hasSteps*lt(0,#ovGoal)'
    for dark in (False,True):
        factor='#dim' if dark else '(1-#dim)'
        track=PAPER if dark else INK
        charge='#FFFFC15C'
        normal='#FFB8C9DD' if dark else INK
        low='#FFFF998B'
        strength=153 if dark else 255
        arc(0,charge_start,sweep_max,track,f'38*{factor}',3.5,1)
        for color,condition in [(normal,'not(#connected)*not(lt(#level,20))'),
                                (low,'not(#connected)*lt(#level,20)'), (charge,'#connected')]:
            arc(0,charge_start,'#batterySweep',color,f'{strength}*{factor}',3.5,'lt(0,#level)*'+condition)
        arc(1,walk_start,sweep_max,track,f'32*{factor}',3.5,goal)
        arc(1,walk_start,'#walkSweep','#FFA1AFBF' if dark else INK,
            f'{strength}*{factor}',3.5,goal+'*lt(0,#ovSteps)')
        el(root,'Text',x=f'{power_x}+8*#connected',y=Y0+str(MID),align='center',alignV='center',
           size=20,bold='true',color=track,textExp="int(#level)+'%'",alpha=f'{215 if dark else 255}*{factor}')
        el(root,'Image',src='bolt_'+('night' if dark else 'day')+'.png',
           x=f'{power_x-36}+ifelse(lt(#level,10),12,lt(#level,100),6,0)',y=Y0+str(MID-9),
           w=13,h=18,alpha=f'255*{factor}',visibility='#connected')

    # A single moving highlight follows the measured progress, never a false fill.
    arc(0,f'0{charge_start}+max(0,#batterySweep-12)*#powerEase','min(12,#batterySweep)',
        '#FFFFEBB5','255*sin(#powerPhase*3.1415926)*(1-#trace)',3.5,'#pulse*lt(0,#level)')

    def text(x,y,alpha,size,extra,color=INK,align='left'):
        el(root,'Text',x=x,y=Y0+y,alignV='center',align=align,alpha=alpha,size=size,color=color,**extra)
    def date(x,y,alpha,size,fmt,color=INK):
        el(root,'DateTime',x=x,y=Y0+y,alignV='center',alpha=alpha,size=size,format=fmt,color=color)

    day='246*(1-#fade)'
    night='215*#detail'
    date(324,'41',day,25,'M月d日  EEE','#FFF8FAFF')
    weather="ifelse(#hasDescription,@ovDescription+'  ','')+@ovTemperature"
    text(842,'41',day,25,dict(textExp=weather,visibility='#hasWeather'),'#FFF8FAFF','right')
    el(root,'Image',src='walk.png',x=324,y=Y0+'419',w=22,h=22,visibility='#hasSteps',alpha=day)
    text(353,'430',day,25,dict(textExp="int(#ovSteps)",visibility='#hasSteps'))
    date('320+#dx','384+#dy',night,26,'MM.dd  EEE',PAPER)
    text('584+#dx','384+#dy',night,25,dict(textExp='@ovTemperature',visibility='#hasWeather'),
         '#FFF4CE87','right')
