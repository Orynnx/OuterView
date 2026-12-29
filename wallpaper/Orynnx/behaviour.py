"""Generate the touch state machine and the reversible AOD timeline in MAML."""
from xml.etree import ElementTree as ET
from layout import (FACE_X, FACE_Y, FACE_SIZE, DREAM_X, DREAM_Y, DREAM_SIZE, LIGHT_STEPS,
                    BACK_DX, BACK_DY, FACE_DX, FACE_DY)

SETTLED='not(#aod)*eq(#progress,0)*not(#pulse)*not(#grab)*not(#lightHeld)*not(#waking)'


def el(parent,tag,**kw):
    return ET.SubElement(parent,tag,{k:str(v) for k,v in kw.items()})


def command(t,k,v,**kw):
    return el(t,'VariableCommand',name=k,expression=v,**kw)


def timeline(root):
    def var(k,v):
        return el(root,'Var',name=k,expression=v)

    for k in ('pet','poke','stamp','mood','sleep','aod','origin','start','grab',
              'pressedAt','travel','side','releaseT','releaseGrip','powerT',
              'lightHeld','lightStart','lightBase','lightEnd','lightLast','lightTap',
              'liveAt','liveX'):
        el(root,'Var',name=k,expression=0,const='true')
    var('dx','(#minute%5-2)*4')
    var('dy','(int(#minute/5)%4-1.5)*8')
    var('age','abs(#time_sys-#stamp)')
    var('wave','sin((#time_sys%4400)*0.001428)')
    # The optional SensorBinder publishes TYPE_GRAVITY in m/s2 (x right, y up,
    # z out of the display). X drives horizontal depth. Z, zero while upright,
    # gives symmetric vertical movement for backward/forward lean. An
    # unavailable binding leaves all axes at zero, which stays at rest.
    var('gravOn','lt(0.04,abs(#ovGravityX)+abs(#ovGravityY)+abs(#ovGravityZ))')
    var('gravX','#gravOn*max(0-1,min(1,#ovGravityX/9.81))')
    var('gravY','#gravOn*max(0-1,min(1,#ovGravityZ/9.81))')
    # While the host is at 0 fps, an external command can still see the old
    # time_sys. Begin on the first updated tick, even after hours in AOD.
    direction=var('direction','#aod')
    changing=el(direction,'Trigger')
    command(changing,'origin','#progress')
    command(changing,'start','#time_sys')
    var('elapsed','max(0,#time_sys-#start)')
    var('progress','min(1,max(0,#origin+ifelse(#aod,1,0-1)*#elapsed/ifelse(#aod,680,560)))')
    # Parallax fades with progress: full depth while awake, zero in AOD so
    # the sleeping clock stays strictly centred.
    var('air','max(0,1-#progress)')
    var('gravTilt','0.72*#gravX*#air')
    var('backDX',f'{BACK_DX}*#gravX*#air')
    var('backDY',f'{BACK_DY}*#gravY*#air')
    # Glass and its refracted backdrop share one translation.
    var('glassDX','#backDX')
    var('glassDY','#backDY')
    var('faceDX',f'{FACE_DX}*#gravX*#air')
    var('faceDY',f'{FACE_DY}*#gravY*#air')
    var('wakePhase','min(1,max(0,(#elapsed-560*#origin)/590))')
    waking=var('waking','not(#aod)*lt(0,#origin)*lt(#wakePhase,1)')
    el(el(waking,'Trigger'),'FrameRateCommand',rate=12,condition=SETTLED)
    moving=var('moving','lt(0,#progress)*lt(#progress,1)')
    stopped=el(moving,'Trigger',condition='not(#moving)')
    el(stopped,'FrameRateCommand',rate=0,condition='#aod')
    el(stopped,'FrameRateCommand',rate=12,condition=SETTLED)

    def ease(key,lo,span):
        var(key+'T',f'min(1,max(0,(#progress-{lo})/{span}))')
        var(key,f'#{key}T*#{key}T*(3-2*#{key}T)')
    ease('fold',0,.50)
    ease('trace',.22,.46)
    ease('glide',.65,.35)
    ease('dim',.015,.365)
    ease('fade',.07,.16)
    ease('detail',.77,.23)
    # Clear the refracted print before lifting the clock away from its source.
    ease('move',.195,.62)
    ease('drop',.345,.635)
    var('arcPath','sin(#progress*3.14159265)*sin(#progress*3.14159265)')

    # BatteryManager status from the optional data source, otherwise use a
    # host-supplied MAML battery state. An increase in level alone isn't a plug event.
    var('powerState','ifelse(#ovBatteryStatus,#ovBatteryStatus,eq(#battery_state,1),2,eq(#battery_state,3),5,0)')
    var('connected','eq(#powerState,2)+eq(#powerState,5)')
    watching=var('charging','eq(#powerState,2)')
    t=el(watching,'Trigger',condition='#charging*not(#aod)')
    command(t,'powerT','#time_sys')
    el(t,'FrameRateCommand',rate=60)
    el(t,'FrameRateCommand',rate=12,delay=1250,delayCondition=SETTLED+'*lt(1190,#powerAge)')
    var('powerAge','max(0,#time_sys-#powerT)')
    var('pulse','#charging*lt(0,#powerT)*lt(#powerAge,1180)*not(#aod)')
    var('powerPhase','min(1,#powerAge/1180)')
    var('powerEase','#powerPhase*#powerPhase*(3-2*#powerPhase)')
    var('hasSteps','lt(0,#ovStepRows)*not(lt(#ovSteps,0))*lt(#ovSteps,1000000)')
    var('hasWeather',"lt(0,#ovWeatherRows)*strMatches(@ovTemperature,'[-+]?[0-9]{1,3}(℃|℉|°C|°F|°)')")
    var('hasDescription','not(strIsEmpty(@ovDescription))*lt(len(@ovDescription),6)')

    # A touch starts as a tap. A long press compresses one cheek. Once the
    # finger travels, use its position relative to the side that was grabbed.
    var('intercept_sys_touch','#grab+#lightHeld')
    var('held','max(0,#time_sys-#pressedAt)')
    var('pull','(#touch_x-#touch_begin_x)*ifelse(#side,1,0-1)')
    var('pressure','ifelse(lt(8,#travel),max(0-3,min(5,#pull/13)),0-3*min(1,max(0,(#held-115)/370)))')
    var('bounceT','min(1,max(0,(#time_sys-#releaseT)/335))')
    var('bounce','#releaseGrip*(1-#bounceT)*(1-#bounceT)*cos(#bounceT*6.7)')
    var('grip','ifelse(#grab,#pressure,#bounce)')
    # Real-time touch layer. These expressions are evaluated on every update;
    # no additional pose bitmaps are recorded for the tap pulse or drag follow.
    # A short damped cosine squashes/leans the portrait toward the finger, then
    # rebounds. Holding or pulling a cheek continuously scales and leans the
    # portrait with the live grip value; release reuses grip's own damped bounce.
    var('liveT','min(1,max(0,(#time_sys-#liveAt)/430))')
    var('liveEnv','(1-#liveT)*(1-#liveT)')
    var('liveWave','#liveEnv*cos(#liveT*6.283185)')
    var('liveDir','max(0-1,min(1,(#liveX-668)/120))')
    var('liveAngle','#liveWave*#liveDir*.95')
    var('dragAngle','(#side*2-1)*#grip*.24')
    var('portraitAngle','#air*(#liveAngle+#dragAngle)')
    var('portraitScaleX','1+#air*(.012*#liveWave+.006*#grip)')
    var('portraitScaleY','1+#air*(0-.016*#liveWave-.004*#grip)')
    var('liveDX','.5*(#side*2-1)*#grip*#air')
    var('amount','int(abs(#grip)+0.5)')
    var('cheekPose','ifelse(#amount,17+#side*8+ifelse(lt(#grip,0),0-#amount,#amount-1),0)')
    var('ear','eq(#mood,8)+eq(#mood,11)')
    var('earStage','ifelse(lt(#age,68),0,lt(#age,128),1,lt(#age,234),2,lt(#age,314),1,lt(#age,407),0,lt(#age,462),1,0)')
    var('active','lt(#age,ifelse(#ear,548,1800))')
    # Hand input takes priority over the short light sweep on wake or charge.
    var('leanT','min(1,max(0,(#time_sys-#lightStart)/130))')
    var('lean','max(0-1,min(1,(#touch_x-582)/220))')
    var('dragLight','#lightBase+(#lean-#lightBase)*#leanT*#leanT*(3-2*#leanT)')
    var('returnT','min(1,max(0,(#time_sys-#lightEnd)/480))')
    var('falloff','(1-#returnT)*(1-#returnT)*(1+2*#returnT)')
    var('returnLight','#gravTilt+(#lightLast-#gravTilt)*#falloff+#lightTap*.72*sin(6.283185*#returnT)*sin(3.141593*#returnT)')
    var('arcT','ifelse(#pulse,#powerPhase,#waking,#wakePhase,1)')
    var('arcLight','ifelse(lt(#arcT,1),(0-.96)*sin(6.283185*#arcT)*sin(3.141593*#arcT),0)')
    var('faceLight','#grip*(#side*2-1)*.104')
    var('tilt','ifelse(#lightHeld,#dragLight,lt(#returnT,1),#returnLight,#grab+#amount,#faceLight+#gravTilt,#arcLight+#gravTilt)')
    var('light',f'{LIGHT_STEPS}*min(1,max(0-1,#tilt))*max(0,1-#progress/.07)')
    var('idle','ifelse(#pulse*lt(190,#powerAge)*lt(#powerAge,980),7,lt(#time_sys%4400,158),1,0)')
    var('pose','ifelse(#grab+#amount,#cheekPose,#sleep,6,#active,#mood+#ear*#earStage,#idle)')
    var('hop','(#active*not(#ear)*max(0,1-#age/600)*sin(#age*0.010472)*6)+#pulse*sin(#powerPhase*3.1415926)*3')
    var('portraitSize',f'{FACE_SIZE}-{FACE_SIZE-DREAM_SIZE}*#fold')
    var('faceIndex','ifelse(lt(0.06,#progress),1,#pose)')
    var('portraitX',f'{FACE_X}+{DREAM_X-FACE_X}*#fold+#dx*#glide+24*#arcPath+#faceDX+#liveDX')
    var('portraitY',f'{FACE_Y}+(#dy-{FACE_Y-DREAM_Y})*#fold+96*#arcPath+(3*#wave-#hop)*(1-#fold)+#faceDY')

    commands=el(root,'ExternalCommands')
    for action in ('init','resume','play','pause','enterAod','exitAod'):
        t=el(commands,'Trigger',action=action)
        if action in ('enterAod','exitAod'):
            enter=action=='enterAod'
            command(t,'aod',int(enter))
            # No sensor wakeups or RSS while the low-power clock is showing.
            el(t,'SensorCommand',target='gravitySource',command='turnOff' if enter else 'turnOn')
            el(t,'FrameRateCommand',rate=60)
            el(t,'FrameRateCommand',rate=0 if enter else 12,delay=730 if enter else 1210,
               delayCondition='#aod*eq(#progress,1)' if enter else SETTLED)
        elif action=='pause':
            el(t,'FrameRateCommand',rate=0)
        else:
            el(t,'FrameRateCommand',rate=12,condition='not(#aod)')
        if action in ('pause','enterAod'):
            for k in ('stamp','pet','grab','releaseGrip','powerT','lightHeld','lightLast','lightEnd','lightTap','liveAt'):
                command(t,k,0)


def controls(root):
    def button(name,x,y,w,h):
        b=el(root,'Button',name=name+'Button',x=x,y=f'(#view_height-572)/2+{y}',w=w,h=h,
             interceptTouch='true',visibility='not(#aod)*eq(#progress,0)')
        return el(b,'Triggers')
    def boost(t,delay):
        el(t,'FrameRateCommand',rate=60)
        el(t,'FrameRateCommand',rate=12,delay=delay,delayCondition=SETTLED)

    for name,x,y,w,h in [('date',300,5,238,62),('power',170,254,100,64)]:
        t=el(button(name,x,y,w,h),'Trigger',action='up')
        command(t,'sleep','not(#sleep)')
        for key in ('stamp','pet','releaseGrip'):command(t,key,0)

    # Stay below the date and above both ear targets. Sliding off the clock
    # returns the material to rest without moving the type or capturing a cheek.
    b=button('glass',305,69,546,128)
    t=el(b,'Trigger',action='down')
    command(t,'lightBase','#tilt')
    command(t,'lightStart','#touch_begin_time')
    command(t,'lightHeld',1)
    el(t,'FrameRateCommand',rate=60)
    for action in ('up','cancel'):
        t=el(b,'Trigger',action=action,condition='#lightHeld')
        command(t,'lightLast','#tilt')
        command(t,'lightEnd','#time_sys')
        command(t,'lightTap','lt(#time_sys-#lightStart,175)*lt(abs(#touch_x-#touch_begin_x),11)' if action=='up' else 0)
        command(t,'lightHeld',0)
        boost(t,540)

    for name,x,y,w,h,mood in [('earLeft',475,199,115,193,8),('earRight',741,199,122,193,11),
                             ('pet',590,240,151,152,None)]:
        b=button(name,x,y,w,h)
        # React as soon as the finger lands. The rendered expression still
        # resolves on release, while this live squash/lean is pure MAML.
        d=el(b,'Trigger',action='down')
        command(d,'liveAt','#touch_begin_time')
        command(d,'liveX','#touch_x')
        el(d,'FrameRateCommand',rate=60)
        c=el(b,'Trigger',action='cancel')
        command(c,'liveAt',0)
        el(c,'FrameRateCommand',rate=12,condition=SETTLED)
        t=el(b,'Trigger',action='up')
        command(t,'sleep',0)
        command(t,'releaseGrip',0)
        if mood is None:
            command(t,'pet','ifelse(lt(abs(#time_sys-#stamp),700),#pet%12+1,1)')
            command(t,'mood','ifelse(eq(#pet,12),3,2)')
        else:
            command(t,'pet',0)
            command(t,'mood',mood)
        command(t,'stamp','#time_sys')
        boost(t,690)

    # A single button covers the whole muzzle so dragging across its centre
    # doesn't transfer the gesture. Release outside the area is a cancel.
    b=button('cheek',458,392,423,180)
    t=el(b,'Trigger',action='down')
    for key in ('pet','sleep','releaseGrip','travel','stamp'):command(t,key,0)
    command(t,'liveAt','#touch_begin_time')
    command(t,'liveX','#touch_x')
    command(t,'side',f'not(lt(#touch_begin_x,{FACE_X+FACE_SIZE//2}))')
    command(t,'pressedAt','#touch_begin_time')
    command(t,'grab',1)
    el(t,'FrameRateCommand',rate=60)
    t=el(b,'Trigger',action='move')
    travel='max(#travel,max(abs(#touch_x-#touch_begin_x),abs(#touch_y-#touch_begin_y)))'
    command(t,'travel',travel)
    for action in ('up','cancel'):
        t=el(b,'Trigger',action=action,condition='#grab')
        if action=='cancel':command(t,'liveAt',0)
        command(t,'travel',travel)
        command(t,'releaseGrip','#pressure')
        command(t,'releaseT','#time_sys')
        command(t,'grab',0)
        if action=='up':
            quick='lt(#travel,9)*lt(#time_sys-#pressedAt,193)'
            command(t,'releaseGrip',0,condition=quick)
            command(t,'mood','4+#poke',condition=quick)
            command(t,'poke','not(#poke)',condition=quick)
            command(t,'stamp','#time_sys',condition=quick)
        boost(t,660)
