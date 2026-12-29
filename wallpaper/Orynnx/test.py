"""Verify the packaged wallpaper and render full-canvas desktop samples."""
from PIL import Image
import math
import subprocess
import simulate as sim
sim.load_package()
from simulate import images, root, v, update, frame, ev, tick, tap, touch, switch
from verify_scene import (check_variants, test_gestures, test_screen, test_material, test_transition,
                          test_gravity, test_live_response)
from verify_type import check_type
from layout import CANVAS, GUARD_EXTRA, glass_states

check_variants()
test_screen()
test_gestures()
test_material()
test_gravity()
test_live_response()
test_transition()
check_type(images,root,v,update,ev)
sim.timers.clear()
sim.fps=12

clock=[a for a in root.findall('Image') if a.get('srcExp','').startswith(("'h'","'m'"))]
assert len(clock)==4
layers=[[a for a in root.findall('Image') if a.get('srcExp','').startswith("'"+prefix)]
        for prefix in ['cast_']+[pose+'crystal' for _,pose in glass_states()]]
assert all(len(group)==4 for group in layers)
for h in range(24):
    for m in range(60):
        v.update(hour24=h,minute=m)
        for group in layers:
            files=[ev(a.get('srcExp')) for a in group]
            assert all(n in images for n in files) and ''.join(n[-5] for n in files)==f'{h:02}{m:02}'
        names=[ev(a.get('srcExp')) for a in clock]
        assert ''.join(n[1] for n in names)==f'{h:02}{m:02}' and all(n in images for n in names)
v.update(hour24=20,minute=8)
# Without example readings the live frame omits weather/steps; the embedded
# light preview intentionally shows the populated version (asserted below).
assert frame(guard=GUARD_EXTRA).size==CANVAS
baseline=v.copy()
switch('enterAod')
tick(950)
for hh,mm in [(0,0),(11,11),(23,59),(20,8)]:
    v.update(hour24=hh,minute=mm)
    pic=frame(guard=GUARD_EXTRA)
    assert ev(clock[0].get('x'))+ev(clock[-1].get('x'))+ev(clock[-1].get('w'))==904
    assert ev(clock[0].get('y'))*2+ev(clock[0].get('h'))==572
# Populated AOD preview is checked against the example-data state at line 76.
assert pic.size==CANVAS
switch('exitAod')
tick(165)
assert .66<v['progress']<.75
tick(635)
v.update(baseline)
sim.timers.clear()

samples=Image.new('RGB',(1120,392))
corners=Image.new('RGB',(1152,576))
for i,(hh,mm) in enumerate([(1,23),(4,56),(17,49),(23,58)]):
    v.update(hour24=hh,minute=mm)
    now=frame(guard=GUARD_EXTRA)
    samples.paste(now.crop((295,60,855,256)),(560*(i%2),196*(i//2)))
    for j,left in enumerate((444,748)):
        cut=now.crop((left,102,left+96,198)).resize((288,288),Image.Resampling.LANCZOS)
        corners.paste(cut,((2*i+j)%4*288,(i//2)*288))
samples.save('glyphs.png')
corners.save('corners.png')

# Example readings appear in the embedded static previews only.
v.update(baseline)
sim.example_data()
assert frame(guard=GUARD_EXTRA).tobytes()==Image.open('preview.png').tobytes()
sequence=v.copy()
switch('enterAod')
tick(850)
assert frame(guard=GUARD_EXTRA).tobytes()==Image.open('aod.png').tobytes()
switch('exitAod')
tick(800)
v.update(sequence)
sim.timers.clear()
shots=[]
steps=[]
encoder=subprocess.Popen(
    'ffmpeg -loglevel error -y -f rawvideo -pix_fmt rgb24 -s 904x572 -r 60 -i pipe:0 -c:v libx264 -threads 4 -preset veryfast -crf 15 -pix_fmt yuv420p -movflags +faststart preview.mp4'.split(),stdin=subprocess.PIPE)
# Native update schedule is driven by frame-rate commands, time and input.
# Sampling at 60Hz below is for the demonstration, not a device fps claim.
events={60:'enterAod',185:'exitAod',947:'enterAod',966:'exitAod'}
presses={264:(650,301),364:(519,282),412:(780,281),633:(726,487),701:(545,485),892:(348,43),930:(218,286)}
with encoder.stdin as output:
    for i in range(1320):
        v['time_sys']=44000800+round(i*1000/60)
        update()
        if i in events:switch(events[i])
        if i==141:v.update(minute=9)
        if i in presses:tap(*presses[i])
        if i==469:touch('down',555,490)
        if 470<=i<=513:touch('move',555-min(65,(i-469)*2.2),490)
        if i==515:touch('up',490,490)
        if i==545:touch('down',748,484)
        if 546<=i<=580:touch('move',748+min(65,(i-545)*2.6),484)
        if 581<=i<=599:touch('move',813-(i-580)*5.4,484)
        if i==601:touch('up',710,484)
        if i==810:
            v.update(ovBatteryStatus=2)
            update()
        if i==926:
            v.update(ovBatteryStatus=3)
            update()
        if i==1060:touch('down',582,132)
        if 1060<i<=1180:
            touch('move',582-228*math.sin((i-1060)*math.pi/80),132)
        if i==1181:touch('up',810,132)
        if i==1240:tap(582,132)
        if i==1100:assert v['light']==-3
        if i==1180:assert v['light']==3
        if i==1319:assert not v['light'] and sim.fps==12
        if i in (103,151):assert v['progress']==1
        if i in (239,1008):assert v['progress']==0
        checks={288:2,375:10,423:13,509:21,577:29,653:4,760:5,845:7,895:6}
        if i in checks:assert v['pose']==checks[i],(i,v['pose'])
        shot=i in (288,375,509,577,653,760)
        step=i in (60,67,73,80,88,103)
        if sim.fps==60 or i%5==0 or i in events or i in presses or i in (141,469,515,545,601,810,845,926,1060,1181,1240) or shot or step:
            pic=frame(guard=GUARD_EXTRA,verify=(i%9==0 or shot or step))
        if shot:shots.append(pic.resize((452,286),Image.Resampling.LANCZOS))
        if step:steps.append(pic.resize((452,286),Image.Resampling.LANCZOS))
        if i==845:pic.save('charging.png')
        output.write(pic.tobytes())
assert encoder.wait()==0
for name,frames in [('poses',shots),('motion',steps)]:
    grid=Image.new('RGB',(1356,572))
    for i,pic in enumerate(frames):grid.paste(pic,(452*(i%3),286*(i//3)))
    grid.save(name+'.png')
print('PASS packaged layout, 1440 clock combinations, 1320-frame preview, AOD, gravity depth, live touch transforms, gestures, power, optical tilt')
