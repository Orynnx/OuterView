"""Geometry and gesture checks on the exact packaged MAML and pose bitmaps."""
from xml.etree import ElementTree as ET
from zipfile import ZipFile
from pathlib import Path
import numpy as np
from PIL import Image
from layout import (APERTURE, CANVAS, GUARD_EXTRA, LENS_X, LENS_Y, FACE_SIZE, FACE_X, FACE_Y, MID,
                    RADIUS, LIGHT_STEPS, PAD_X, PAD_Y, BACK_DX, BACK_DY, FACE_DX, FACE_DY)
from clock_type import CENTER_X, CENTER_Y, HEIGHT, WIDTH, OFFSETS
import simulate as sim
from simulate import v, update, tap, touch, switch, tick, root, images, ev, frame, holes_mask


def check_variants():
    assert root.find('VariableBinders') is not None
    with ZipFile(sim.package) as data:
        assert data.testzip() is None
        folder=sim.package.parent
        assert data.read('preview/preview_light.png')==(folder/'preview.png').read_bytes()
        assert data.read('preview/preview_dark.png')==(folder/'aod.png').read_bytes()
        enhanced=ET.fromstring(data.read('manifest.xml'))
        bindings=enhanced.find('VariableBinders')
        assert [k.tag for k in bindings]==['SensorBinder','BroadcastBinder','ContentProviderBinder','ContentProviderBinder']
        gravity=bindings[0]
        assert gravity.get('name')=='gravitySource' and gravity.get('type')=='gravity'
        assert gravity.get('rate')=='1' and gravity.get('threshold')=='0.02'
        assert [(k.get('name'),k.get('index'),k.get('type')) for k in gravity]==[
            ('ovGravityX','0','double'),('ovGravityY','1','double'),('ovGravityZ','2','double')]
        assert bindings[1].get('action')=='android.intent.action.BATTERY_CHANGED'
        assert [k.get('columns') for k in bindings[2:]]==['temperature,description','steps,goal']
        commands=enhanced.findall('ExternalCommands/Trigger/SensorCommand')
        assert [(k.get('target'),k.get('command')) for k in commands]==[
            ('gravitySource','turnOff'),('gravitySource','turnOn')]
    sky=np.asarray(images['sky.png'].convert('RGB'))
    wide=np.asarray(images['sky_motion.png'].convert('RGB'))
    assert wide.shape==(572+2*PAD_Y,904+2*PAD_X,3)
    assert np.array_equal(wide[PAD_Y:PAD_Y+572,PAD_X:PAD_X+904],sky)
    assert np.min(sky[:,:,2])>72 and np.min(sky.mean(axis=2))>50
    for cy in LENS_Y:
        aperture=sky[cy-90:cy+90,LENS_X-90:LENS_X+90]
        assert np.ptp(aperture[:,:,2])>10, 'flat camera placeholder'
    print('PASS single enhanced build carries gravity, battery and both content binders; live motion/display/gesture commands match')


def test_screen():
    # Measure all ten digits at each location against all posed ears, including
    # the highest possible excursion of each pose. One bound covers all times.
    high=0
    worst=None
    bottom=0
    for i in range(30):
        pose=images[f'fox_{i}.png'].getchannel('A')
        l,t,r,b=pose.getbbox()
        assert min(l,t,pose.width-r,pose.height-b)>0,(i,(l,t,r,b))
        mask=pose.resize((FACE_SIZE,FACE_SIZE),Image.Resampling.LANCZOS)
        pos_y = FACE_Y - (10 if i in (2,3,4,5) else 6 if i==7 else 3)
        for j,off in enumerate(OFFSETS):
            x=int(CENTER_X+off*WIDTH)-FACE_X
            y=CENTER_Y-HEIGHT//2-pos_y
            ear=np.asarray(mask.crop((x,y,x+WIDTH,y+HEIGHT)),np.float32)/255
            for n in range((3,10,6,10)[j]):
                ink=np.asarray(images[f'h{n}.png'].getchannel('A'),np.float32)
                fraction=(ear*ink).sum()/ink.sum()
                if fraction>high:high,worst=fraction,(i,j,n)
        # Deliberate bottom crop. Verify all visible details above the chin
        # at the lowest point in the breathing cycle, including the tongue.
        l,t,r,b=mask.getbbox()
        assert FACE_X+l>=0 and FACE_X+r<=CANVAS[0]-20
        crop=FACE_Y+3+b-CANVAS[1]
        assert 12<=crop<=25,(i,crop)
        low=FACE_Y+3+501*FACE_SIZE/pose.height
        assert low<CANVAS[1]-8,(i,low)
        bottom=max(bottom,crop)
    print('PASS all 30 poses, maximum chin crop',bottom,'px, mouth and cheek marks above edge')
    print('Max ear / single digit coverage',round(float(high)*100,2),'% for pose, slot, digit',worst)
    assert high<.13,worst
    # Mouth in the face directly below the nose, measured in the original
    # render. Asymmetrical deliberate expressions are not neutral poses.
    for i in (0,1):
        a=np.asarray(images[f'fox_{i}.png'].convert('L'))
        my,mx=np.where(a[469:500,218:355]<178)
        ny,nx=np.where(a[417:443,253:320]<90)
        centre=253+np.mean(nx)
        lip_mid=218+(int(mx.min())+int(mx.max()))/2
        tilt=abs(float(my[mx<68].mean()-my[mx>68].mean()))
        print(f'Face {i}: nose {centre:.2f}, lips {lip_mid:.2f}, asymmetry {tilt:.2f} px')
        assert abs(centre-lip_mid)<2.5 and tilt<1.0

    saved=v.copy()
    # Check rectangles against the enlarged apertures. The bitmap overlays
    # are only used in these assertions. Samples and video keep the real canvas.
    guard=holes_mask(GUARD_EXTRA)
    assert RADIUS-1.75-APERTURE-GUARD_EXTRA>=3
    for mode in (0,1):
        v.update(aod=mode,direction=mode,origin=mode,start=v['time_sys'])
        for n in range(101):
            for status in (2,3,5):
                v.update(battery_level=n,ovBatteryStatus=status)
                update()
                assert v['level']==n and abs(v['batterySweep']-n*.96)<1e-6
                for a in root.findall('Text'):
                    if not a.get('bold') or ev(a.get('alpha'))<=0:continue
                    x,y=[round(ev(a.get(k))) for k in 'xy']
                    label=sim.text_label(a)
                    box=sim.font(int(a.get('size')),True).getbbox(label,anchor='mm')
                    region=(x+box[0],y+box[1],x+box[2],y+box[3])
                    assert guard.crop(region).getextrema()[1]<10,(mode,n,status,region)
                    assert y==MID and region[2]<278
        for n in (0,1,9,10,19,20,50,99,100):
            for status in (2,3):
                v.update(battery_level=n,ovBatteryStatus=status)
                frame(guard=GUARD_EXTRA)
    sim.timers.clear()
    v.update(saved)
    update()
    print(f'PASS 606 battery states with +{GUARD_EXTRA} px camera protectors, including full charge and low battery')


def test_gestures():
    saved=v.copy()
    for x,step in ((527,8),(772,11)):
        tap(x,281)
        assert v['pose']==step
        tick(179)
        assert v['pose']==step+2
        tick(560)
        assert not v['active']
    for x,sign,base in ((559,-1,14),(743,1,22)):
        touch('down',x,487)
        tick(536)
        assert v['pose']==base and v['grip']==-3 and v['intercept_sys_touch']==1
        for k in range(1,6):
            touch('move',x+sign*13*k,484)
            assert v['pose']==base+2+k,(v['pose'],k)
        touch('up',x+sign*65,484)
        assert not v['grab'] and v['grip']==5 and not v['active'] and not v['intercept_sys_touch']
        tick(125)
        assert v['grip']<0
        tick(275)
        assert not v['grip'] and not v['active'] and not v['grab']
        touch('down',x,488)
        touch('move',x-sign*37,486)
        assert v['pose']==base
        touch('up',0,560)
        tick(681)
        assert not v['grab'] and not v['active'] and sim.fps==12
    tap(548,480)
    assert v['pose']==4
    tap(745,487)
    assert v['pose']==5
    tap(386,42)
    assert v['pose']==6
    tap(218,286)
    assert not v['sleep']
    for gap,expected in [(200,2)]*9+[(700,2)]+[(220,2)]*10+[(310,3),(100,2)]:
        tick(gap)
        tap(649,320)
        assert v['pose']==expected,(gap,v['pet'],v['pose'])
    touch('down',570,478)
    touch('move',515,480)
    switch('enterAod')
    tick(800)
    tap(657,318)
    assert not v['pet'] and not v['grab'] and v['progress']==1 and sim.fps==0
    switch('exitAod')
    tick(170)
    a=v['progress']
    switch('enterAod')
    assert v['progress']==a
    tick(61)
    b=v['progress']
    switch('exitAod')
    assert v['progress']==b and b>a
    tick(900)
    assert v['progress']==0 and v['waking'] and sim.fps==60
    tick(400)
    assert v['progress']==0 and not v['waking'] and sim.fps==12
    v.update(ovBatteryStatus=2)
    update()
    assert v['pulse'] and sim.fps==60
    tick(500)
    assert v['pose']==7
    tick(820)
    assert not v['pulse'] and sim.fps==12
    v.update(ovBatteryStatus=5)
    update()
    assert v['connected'] and not v['pulse']
    v.update(ovBatteryStatus=3)
    update()
    assert not v['connected']
    for rows,temp,steps,weather_ok,steps_ok in ((0,'0℃',0,0,0),(1,'--',-1,0,0),(1,'-21℃',0,1,1),
                  (1,'0℃',1445,1,1),(1,'105℉',6378,1,1),(1,'',36,0,1)):
        v.update(ovWeatherRows=rows,ovTemperature=temp,ovStepRows=rows,ovSteps=steps)
        update()
        assert (v['hasWeather'],v['hasSteps'])==(weather_ok,steps_ok)
    sim.timers.clear()
    v.update(saved)
    update()
    print('PASS ears, both cheeks, hold/drag/rebound, release outside, sleep, 12 taps, reversal, charge event, empty data')


def test_transition():
    # Check the entire time rectangle, including a 2 px filter margin, against
    # all pixels of both portraits as soon as the sleeping outline appears.
    # Minute zero puts the portrait furthest left and highest of all minutes.
    saved=v.copy()
    masks=[np.asarray(images[src].getchannel('A')) for src in ('fox_1.png','dream.png')]
    from math import ceil
    checked=0
    for ms in range(681):
        v.update(start=10000,time_sys=10000+ms,stamp=0,minute=0,origin=0,direction=1,aod=1)
        update()
        size=v['portraitSize']
        y=v['portraitY']-(3+3*v['wave'])*(1-v['fold'])
        x=v['portraitX']
        assert x+size+16*v['glide']<=CANVAS[0]
        if v['trace']<=0:continue
        right=v['clockX']+2.25*v['digitW']+2
        bottom=v['clockY']+.42*v['digitH']+2
        checked+=1
        for mask in masks:
            edge_x=ceil((right-x)*mask.shape[1]/size)
            edge_y=ceil((bottom-y)*mask.shape[0]/size)
            if min(edge_x,edge_y)>0:
                assert not np.any(mask[:edge_y,:edge_x]>15),(ms,x,y,right,bottom)
    sim.timers.clear()
    v.update(saved)
    update()
    print('PASS 681 transition positions, including',checked,'with sleep outline and no time collision')


def test_material():
    saved=v.copy()
    # Exclude the animated ear tips and their small shadows below this line.
    bounds=(302,63,854,186)
    def crop():
        return np.asarray(frame(guard=GUARD_EXTRA).crop(bounds),dtype=np.int16)
    neutral=crop()
    touch('down',582,133)
    tick(160)
    assert sim.fps==60 and v['lightHeld'] and v['intercept_sys_touch']
    frames=[]
    for n in range(-30,31):
        touch('move',582+n*(220/30),138)
        tick(11)
        assert abs(v['light']-LIGHT_STEPS*n/30)<.0001
        assert not v['grab'] and v['clockX']==582 and v['clockY']==148
        frames.append(crop())
    assert np.array_equal(neutral,frames[30])
    # A real light change must darken some parts while illuminating others.
    diff=frames[-1]-frames[0]
    assert np.count_nonzero(diff>25)>1500 and np.count_nonzero(diff<-25)>1500
    assert max(np.abs(a-b).max() for a,b in zip(frames,frames[1:]))<25
    touch('up',802,138)
    assert not v['intercept_sys_touch'] and not v['lightHeld']
    tick(240)
    assert abs(v['tilt']-.5)<.0001
    tick(350)
    assert sim.fps==12 and np.array_equal(crop(),neutral)
    tap(589,120)
    tick(118)
    assert v['light']>1 and not v['active']
    tick(460)
    assert not v['light'] and sim.fps==12
    touch('down',330,129)
    tick(160)
    touch('up',101,510)
    tick(600)
    assert not v['lightHeld'] and not v['light'] and sim.fps==12
    touch('down',717,165)
    tick(188)
    switch('enterAod')
    tick(735)
    assert not v['lightHeld'] and not v['light'] and sim.fps==0
    switch('exitAod')
    tick(725)
    assert v['waking'] and v['light']<0
    tick(290)
    assert v['light']>0
    tick(305)
    assert not v['waking'] and not v['light'] and sim.fps==12
    sim.timers.clear()
    v.update(saved)
    update()
    print('PASS 61 drag samples, bilateral highlights, release, tap, cancel, sleep during touch, wake and settle')


def test_gravity():
    saved=v.copy()
    saved_timers=list(sim.timers)
    # With no SensorBinder update (portable edition or absent sensor) the art
    # must remain exactly at rest rather than jump to an extreme axis value.
    v.update(ovGravityX=0,ovGravityY=0,ovGravityZ=0)
    update()
    base={k:v[k] for k in ('portraitX','portraitY','clockX','clockY','tilt','light')}
    assert not v['gravOn'] and v['backDX']==v['backDY']==v['faceDX']==v['faceDY']==0
    assert base['tilt']==base['light']==0 and sim.sensor_enabled
    # Upright: only y is populated. It proves the sensor is live but does not
    # move the composition; z is the forward/back tilt signal.
    v.update(ovGravityY=9.81)
    update()
    assert v['gravOn'] and v['gravX']==v['gravY']==0
    assert all(abs(v[k]-base[k])<1e-9 for k in ('portraitX','portraitY','tilt','light'))
    # Lateral response is continuous, monotonic, symmetric and proportional.
    last=-1
    for n in range(-20,21):
        raw=n/20*9.81
        v.update(ovGravityX=raw,ovGravityY=9.81,ovGravityZ=0)
        update()
        gx=n/20
        assert abs(v['gravX']-gx)<1e-9
        assert v['gravY']==0
        assert abs(v['backDX']-BACK_DX*gx)<1e-9
        assert v['glassDX']==v['backDX'] and v['glassDY']==v['backDY']
        assert abs(v['faceDX']-FACE_DX*gx)<1e-9
        assert abs(v['portraitX']-(base['portraitX']+FACE_DX*gx))<1e-9
        assert abs(v['tilt']-.72*gx)<1e-9
        assert abs(v['light']-LIGHT_STEPS*v['tilt'])<1e-9
        assert v['tilt']>last
        last=v['tilt']
    # Screen-normal axis moves the foreground and backplate vertically in
    # opposite directions. It does not change lateral specular direction.
    for raw,gy in [(-9.81,-1),(-6,-6/9.81),(0,0),(4,4/9.81),(9.81,1)]:
        v.update(ovGravityX=0,ovGravityZ=raw)
        update()
        assert abs(v['gravY']-gy)<1e-9
        assert abs(v['backDY']-BACK_DY*gy)<1e-9 and abs(v['faceDY']-FACE_DY*gy)<1e-9
        assert abs(v['portraitY']-(base['portraitY']+FACE_DY*gy))<1e-9
        assert v['tilt']==0 and v['light']==0
    # Sensor magnitudes beyond 1 g clamp cleanly; all-zero readings stay idle.
    v.update(ovGravityX=30,ovGravityZ=-30)
    update()
    assert (v['gravX'],v['gravY'])==(1,-1)
    assert (v['backDX'],v['backDY'],v['faceDX'],v['faceDY'])==(BACK_DX,-BACK_DY,FACE_DX,-FACE_DY)
    v.update(ovGravityX=-30,ovGravityZ=30)
    update()
    assert (v['gravX'],v['gravY'])==(-1,1)
    v.update(ovGravityX=0,ovGravityZ=0,ovGravityY=0)
    update()
    assert all(abs(v[k]-base[k])<1e-9 for k in ('portraitX','portraitY','tilt','light'))

    # A live touch still takes priority over gravity lighting. It starts from
    # the gravity-biased highlight and, once released, settles back to that
    # bias instead of jumping to the old zero-tilt neutral.
    v.update(ovGravityX=4.905,ovGravityY=8.49,ovGravityZ=0)
    update()
    bias=v['tilt']
    assert abs(bias-.36)<1e-9
    touch('down',582,133)
    tick(160)
    assert v['lightHeld'] and abs(v['lightBase']-bias)<1e-9
    touch('move',802,138)
    tick(160)
    assert abs(v['tilt']-1)<1e-9 and abs(v['light']-LIGHT_STEPS)<1e-9
    touch('up',802,138)
    tick(240)
    assert not v['lightHeld'] and 0<bias<v['tilt']<1
    tick(420)
    assert abs(v['tilt']-bias)<1e-9 and abs(v['light']-LIGHT_STEPS*bias)<1e-9
    assert sim.fps==12

    # Entering AOD fades every offset to zero and unregisters the gravity
    # listener; waking at an intermediate progress restores motion gradually.
    v.update(ovGravityX=9.81,ovGravityY=0,ovGravityZ=9.81)
    update()
    assert v['tilt']>.7 and v['faceDX']==FACE_DX and v['backDX']==BACK_DX
    switch('enterAod')
    assert not sim.sensor_enabled
    tick(850)
    assert v['progress']==1 and v['air']==0
    assert v['tilt']==v['backDX']==v['backDY']==v['faceDX']==v['faceDY']==v['glassDX']==v['glassDY']==0
    assert v['clockX']==452 and v['clockY']==286
    assert v['portraitX']==648+(v['minute']%5-2)*4
    assert sim.fps==0
    # Even if the last sensor values stay in variables while asleep they
    # cannot move the AOD composition.
    update()
    assert v['portraitX']==648+(v['minute']%5-2)*4 and v['tilt']==0
    switch('exitAod')
    assert sim.sensor_enabled
    tick(170)
    assert 0<v['air']<1
    assert abs(v['backDX']-BACK_DX*v['air'])<1e-9
    assert abs(v['faceDX']-FACE_DX*v['air'])<1e-9
    tick(1100)
    assert v['progress']==0 and v['air']==1 and not v['waking']
    assert abs(v['tilt']-.72)<1e-9
    sim.timers.clear(); sim.timers.extend(saved_timers)
    v.update(saved)
    update()
    print('PASS 41 continuous gravity tilts, upright/missing rest, vertical depth, touch priority, AOD sensor gating and fade')


def test_live_response():
    saved=v.copy()
    saved_timers=list(sim.timers)
    def reset():
        sim.timers.clear(); sim.timers.extend(saved_timers)
        v.clear(); v.update(saved); update()
    def portrait_array():
        return np.asarray(frame(guard=GUARD_EXTRA).crop((448,165,904,572)),dtype=np.int16)
    reset()
    assert v['liveWave']==0 and v['portraitAngle']==0 and v['portraitScaleX']==v['portraitScaleY']==1
    neutral=portrait_array()
    # Touch-down on the forehead reacts immediately, before the finger lifts.
    touch('down',642,300)
    assert sim.fps==60
    assert v['liveAt']==v['touch_begin_time']==v['time_sys'] and v['liveX']==642
    assert v['liveT']==0 and v['liveEnv']==v['liveWave']==1
    assert abs(v['liveDir']-(-26/120))<1e-9
    assert abs(v['portraitAngle']-(-26/120*.95))<1e-9
    assert v['portraitScaleX']==1.012 and v['portraitScaleY']==.984
    assert v['grip']==0 and v['pose']!=2
    immediate=portrait_array()
    assert np.count_nonzero(np.any(immediate!=neutral,axis=2))>10000
    # The transform is continuous between frames: squish relaxes into a
    # rebound instead of switching to another pose bitmap.
    tick(43)
    assert abs(v['liveT']-.1)<1e-9 and 0<v['liveWave']<1
    assert 1<v['portraitScaleX']<1.012 and .984<v['portraitScaleY']<1
    assert v['liveDir']<0 and -26/120*.95<v['portraitAngle']<0
    first=portrait_array()
    tick(150)
    assert v['liveWave']<0 and v['portraitScaleX']<1 and v['portraitScaleY']>1
    assert v['portraitAngle']>0
    rebound=portrait_array()
    assert np.count_nonzero(np.any(first!=rebound,axis=2))>5000
    touch('up',642,300)
    assert v['mood']==2 and v['active']
    tick(237)
    assert v['liveT']==1 and abs(v['liveWave'])<1e-12
    assert v['portraitAngle']==0 and v['portraitScaleX']==v['portraitScaleY']==1
    tick(470)
    assert sim.fps==12
    # The direction of the instant lean follows the finger across the head.
    reset()
    touch('down',740,300)
    right=v['portraitAngle']
    assert right>0 and v['portraitScaleX']==1.012
    tick(431)
    assert abs(v['liveWave'])<1e-12
    touch('up',740,300)
    reset()
    # A held cheek is analog: adjacent pixels that map to one same rendered
    # pose still move the live rotation, scale and follow translation.
    touch('down',559,487)
    tick(600)
    assert v['grab'] and v['grip']==-3 and v['liveWave']==0
    assert v['portraitAngle']>0 and v['portraitScaleX']<1 and v['portraitScaleY']>1 and v['liveDX']>0
    touch('move',559-30,487)
    a30=(v['pose'],v['grip'],v['portraitAngle'],v['portraitScaleX'],v['portraitScaleY'],v['liveDX'])
    touch('move',559-31,487)
    a31=(v['pose'],v['grip'],v['portraitAngle'],v['portraitScaleX'],v['portraitScaleY'],v['liveDX'])
    assert a30[0]==a31[0]==18
    assert a30[1]!=a31[1]
    assert a30[2]<0 and a30[2]>a31[2] and a30[3]<a31[3] and a30[4]>a31[4] and a30[5]>a31[5]
    # Pull farther: the real-time response keeps growing smoothly even though
    # the expression atlas only has eight levels per side.
    seen=set()
    for dx in range(32,66):
        touch('move',559-dx,487)
        seen.add((round(v['portraitAngle'],6),round(v['portraitScaleX'],6)))
    assert len(seen)>20 and v['grip']==5 and v['pose']==21
    assert abs(v['portraitAngle']-(-1.2))<1e-9
    assert abs(v['portraitScaleX']-1.03)<1e-9 and abs(v['portraitScaleY']-.98)<1e-9
    assert abs(v['liveDX']+2.5)<1e-9
    held=portrait_array()
    touch('up',559-65,487)
    assert not v['grab'] and v['grip']==5 and abs(v['portraitAngle']+1.2)<1e-9
    tick(120)
    assert abs(v['grip']-5)>0.1 and abs(v['portraitAngle']+1.2)>0.01
    assert np.count_nonzero(np.any(portrait_array()!=held,axis=2))>5000
    tick(250)
    assert abs(v['grip'])<1e-9 and abs(v['portraitAngle'])<1e-9 and abs(v['liveDX'])<1e-9
    assert abs(v['portraitScaleX']-1)<1e-9 and abs(v['portraitScaleY']-1)<1e-9
    tick(320)
    assert sim.fps==12
    reset()
    # Mirror check on the right cheek.
    touch('down',740,487)
    tick(600)
    assert v['side']==1 and v['grip']==-3 and v['portraitAngle']<0 and v['liveDX']<0
    touch('move',740+60,487)
    assert v['grip']>4 and v['portraitAngle']>0 and v['liveDX']>0 and v['portraitScaleX']>1
    touch('up',740+60,487)
    tick(700)
    assert sim.fps==12 and abs(v['grip'])<1e-9
    reset()
    print('PASS immediate tap pulse (lean+squash+rebound) and analog drag follow: 33 pulls, same-pose 1px steps, 2-sided release bounce')
