"""Evaluate the actual packaged MAML expressions and verify sensor/pose bounds."""
from pathlib import Path
import math,sys,zipfile
from xml.etree import ElementTree as ET

HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
import simulate as sim

def check():
    with zipfile.ZipFile(HERE.parent/'Orynnx-StarNap-3D.mrc') as z:
        assert z.testzip() is None
        root=ET.fromstring(z.read('manifest.xml'))
        config=ET.fromstring(z.read('var_config.xml'))
        assert config.find("SeekBar[@name='cfgGyro']").get("to")=="3"
        assert root.find("GLScene").get("frameRate")=="60"
        assert config.find("SeekBar[@name='cfgRing']").get("default")=="2"
        assert all(p.get("glb") in z.namelist() for p in root.findall(".//Primitive"))
    for t in root.iter("Trigger"):
        for c in t.findall("GLCommand"):
            t.remove(c)
    sim.FUN.update(sqrt=math.sqrt,pow=math.pow,sinh=math.sinh,cosh=math.cosh)
    v=sim.v
    for a in root.findall("Var"):
        v.setdefault(a.get("name"),0)
    sim.load(root,{})
    sim.example_data()
    sim.switch("init")
    def advance(n):
        for _ in range(n):sim.tick(17)
    advance(20)

    assert v["cfgReverse"]==1 and v["headDX"]==v["headDY"]==0
    for hx in (0,12,24):
        for hy in (0,10,14):
            v.update(cfgHeadX=hx,cfgHeadY=hy)
            advance(32)
            dx,dy=(hx-12)*4,(hy-10)*4
            assert abs(v["posX3d"]*68-dx)<.01 and abs(v["posY3d"]*68+dy)<.01
            for x,y,name in ((525,286,"earLeft"),(780,286,"earRight"),(669,313,"pet"),
                             (660,472,"cheek"),(678,472,"cheek")):
                sim.touch("down",x+dx,y+dy)
                assert sim.pressed.get("name")==name+"Button"
                if name=="cheek":assert v["side"]==int(x>=669)
                sim.touch("cancel",x+dx,y+dy)
    v.update(cfgHeadX=12,cfgHeadY=10)
    advance(40)
    v.update(ovGravityX=3,ovGravityZ=2)
    advance(20)
    assert max(v[k] for k in ("yaw3d","pitch3d","gazeX","gazeY","gravX","gravY"))<0
    v.update(cfgReverse=0)
    advance(20)
    assert min(v[k] for k in ("yaw3d","pitch3d","gazeX","gazeY","gravX","gravY"))>0
    v.update(ovGravityX=0,ovGravityZ=0)
    sim.switch("init")
    advance(36)
    print("position, hit regions and both directions OK")
    # Ring centre, protection clearance, and maximum stroke extent.
    for mode in range(5):
        v["cfgRing"]=mode
        for arc in root.findall("Arc"):
            x,y=sim.ev(arc.get("x")),sim.ev(arc.get("y"))
            assert x==146 and y in (147,425)
            r=sim.ev(arc.get("w"))/2
            assert r==148+mode*4==sim.ev(arc.get("h"))/2
            assert r-2>=146 and x+r+2<=312
            assert abs(y-286)-r*math.sin(math.radians(42))-2>25
    v.update(cfgRing=2,ovGravityX=3)
    for step in range(1,12):
        sim.tick(17)
        if step==1:
            assert v["motionBoost"] and sim.fps==60
        if v["yaw3d"]>.5*.56*math.tanh(3*1.7/9.81):
            print("half turn by",step*17,"ms")
            break
    assert step<=5
    v.update(ovGravityX=0)
    sim.switch("init")
    advance(42)
    assert not v["motionBoost"]
    angles=[]
    for mode in (0,1,2,3):
        v.update(cfgGyro=mode,ovGravityX=0,ovGravityZ=0)
        sim.switch("init")
        advance(20)
        v.update(ovGravityX=2,ovGravityZ=1)
        advance(48)
        angles.append(round(math.degrees(v["yaw3d"]),3))
    print("yaw by mode",angles)
    assert 0<angles[0]<angles[1]<angles[2] and abs(angles[3])<.01
    v.update(cfgGyro=2,ovGravityX=0,ovGravityZ=0)
    advance(20)
    for n in range(120):
        v.update(ovGravityX=(-1)**n*.04,ovGravityZ=(-1)**n*.03)
        sim.tick(17)
        assert abs(v["yaw3d"])+abs(v["pitch3d"])<.0001
    v.update(ovGravityX=8,ovGravityZ=4)
    advance(48)
    assert v["gazeX"]>0 and v["gazeY"]>0
    print("tracking",v["yaw3d"],v["pitch3d"],v["gazeX"])
    for dt in (17,33,83):
        v.update(ovGravityX=0,ovGravityZ=0)
        sim.switch("init")
        advance(30)
        # Even slow deliberate motion must not be mistaken for rest.
        for n in range(1,2001//dt+1):
            v.update(ovGravityX=n*dt*.002,ovGravityZ=n*dt*.001)
            sim.tick(dt)
        assert abs(v["baseX"])<.001
        before=v["yaw3d"]
        for _ in range(900//dt):sim.tick(dt)
        assert v["yaw3d"]>before*.97
        for _ in range(3200//dt):sim.tick(dt)
        assert abs(v["yaw3d"])+abs(v["pitch3d"])<.001
        assert v["gravX"]==v["gravY"]==0
        print(dt,"ms, pan and recenter OK")
    v.update(cfgAutoCal=0,ovGravityX=3,ovGravityZ=2)
    advance(260)
    assert v["yaw3d"]>.2
    v.update(cfgAutoCal=1)
    sim.switch("enterAod")
    advance(55)
    assert v["dim"]==1 and not sim.sensor_enabled
    sim.switch("exitAod")
    advance(60)
    assert v["dim"]==0 and sim.sensor_enabled
    print("wake",v["yaw3d"],v["pitch3d"])
    assert abs(v["yaw3d"])+abs(v["pitch3d"])<.001
if __name__=="__main__": check()
