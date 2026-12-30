"""Build the full pure-MRC 3D Orynnx rear-screen wallpaper.

Features:
    - Layer 0 (bottom): GLScene (viewType="texture", layerType="bottom") draws
      the exact procedural silk-wave sky backdrop (matching optics.py with
      #backDX/#backDY parallax) followed by the real-time MGL2 3D Orynnx head
      (21 source parts batched into 14 draws from the official gltfpack GLB, including all 7
      Contour #1E2141 inverted-hull ink outlines, linear->sRGB toon shading,
      independent indexed irises from the original atlas with smooth eyelid blink/smile
      transitions, independent eyebrows, animated ear folds & bangs sway,
      official orynnx.org/about/ 2D cheekPull mask + tanh soft clamp +
      ink-shell back-off + underdamped spring rebound, and responsive YXZ
      gravity/gyro head tracking).
    - Layer 1 (top, MAML 2D InnerView): naturally transparent ARGB canvas
      (clearCanvas="false" so hardware CLEAR never erases GLScene!) drawing
      the liquid-glass clock (+#glassDY fixed), date, weather, steps, battery
      arc, charging pulse, and touch hit zones. Entering AOD smoothly fades
      in pure OLED #000000 night.png + dream.png closed-eye line art while
      pausing GLScene.

Outputs:
    D:\\OuterView\\wallpaper\\Orynnx\\Orynnx-StarNap-3D.mrc
"""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
from xml.etree import ElementTree as ET
import json
import re
import struct
import sys

HERE = Path(__file__).resolve().parent
ROOT_DIR = HERE.parent
sys.path.insert(0, str(ROOT_DIR))

from PIL import Image  # noqa: E402
from bindings import binders  # noqa: E402
from layout import glass_states  # noqa: E402
import make as legacy_make  # noqa: E402


INK_BODY = (0,)          # Ink_outline, Cheek_fan_R/L, Rear_swept_coat
TOON_BODY = (9,)  # Cheek_fan, Rear_coat, Skull, Nose
EAR_R, INK_EAR_R = 7, 1          # Screen-left (-X) Pinna_R
EAR_L, INK_EAR_L = 8, 2          # Screen-right (+X) Pinna_L
FRINGE, INK_FRINGE = 12, 6       # Bangs
BROW_R, BROW_L = 16, 17          # 16=+X (screen right), 17=-X (screen left)
EYE_L, EYE_R = 14, 15            # 14=+X (screen right), 15=-X (screen left)
MOBILE_PARTS = (0, 1, 2, 6, 7, 8, 9, 12)
ALL_PARTS = MOBILE_PARTS + (14, 15, 16, 17, 19, 20)
SHADERS = (
    "sky.vert", "sky.frag",
    "ink.vert", "ink.frag",
    "ink_part.vert",
    "paint.vert", "paint.frag",
    "part.vert",
    "brow.vert",
    "eye.vert", "eye.frag", "lid.vert", "lid.frag",
)

GL_NAME = "liveHeadGL"
OUT_MRC = ROOT_DIR / "Orynnx-StarNap-3D.mrc"
OUT_XML = HERE / "manifest-full-3d.xml"
BG_GLB = HERE / "parts" / "bg-quad.glb"
NIGHT_OLED = HERE / "night-oled.png"


def el(parent, tag, **attrs):
    return ET.SubElement(parent, tag, {k: str(v) for k, v in attrs.items()})


def uniform(parent, name, kind, expression):
    el(parent, "Uniform", name=name, type=kind, valueExp=expression)


def write_bg_quad_glb(path):
    """Write a minimal indexed single-primitive POSITION-only fullscreen quad GLB."""
    verts = struct.pack(
        "<12f",
        -1.0, -1.0, 0.0,
         1.0, -1.0, 0.0,
         1.0,  1.0, 0.0,
        -1.0,  1.0, 0.0,
    )
    idxs = struct.pack("<6H", 0, 1, 2, 0, 2, 3)
    buf = verts + idxs
    gltf = {
        "asset": {"version": "2.0"},
        "scene": 0,
        "scenes": [{"nodes": [0]}],
        "nodes": [{"mesh": 0}],
        "meshes": [{
            "primitives": [{
                "attributes": {"POSITION": 0},
                "indices": 1,
                "mode": 4,
            }]
        }],
        "accessors": [
            {
                "bufferView": 0,
                "componentType": 5126,
                "count": 4,
                "type": "VEC3",
                "min": [-1.0, -1.0, 0.0],
                "max": [1.0, 1.0, 0.0],
            },
            {
                "bufferView": 1,
                "componentType": 5123,
                "count": 6,
                "type": "SCALAR",
                "min": [0],
                "max": [3],
            },
        ],
        "bufferViews": [
            {"buffer": 0, "byteOffset": 0, "byteLength": len(verts), "target": 34962},
            {"buffer": 0, "byteOffset": len(verts), "byteLength": len(idxs), "target": 34963},
        ],
        "buffers": [{"byteLength": len(buf)}],
    }
    jbytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    jbytes += b" " * ((4 - len(jbytes) % 4) % 4)
    bbytes = buf + b"\x00" * ((4 - len(buf) % 4) % 4)
    total = 12 + 8 + len(jbytes) + 8 + len(bbytes)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(
        struct.pack("<III", 0x46546C67, 2, total)
        + struct.pack("<II", len(jbytes), 0x4E4F534A) + jbytes
        + struct.pack("<II", len(bbytes), 0x004E4942) + bbytes
    )


def projection(m):
    # Three.js Euler YXZ, projected orthographically in the vertex shader.
    for k,offset in zip("XYZ",("#posX3d","#posY3d","0")):
        uniform(m,k,"float4",f"#r{k}0,#r{k}1,#r{k}2,{offset}")


def live_uniforms(material, include_pull=True):
    projection(material)
    if include_pull:
        uniform(material, "uPull", "float4", "#pullX3d,#pullY3d,#s3d,#liveWave*#air")

    uniform(material, "uRoll", "float4", "cos(#roll3d),sin(#roll3d),#cfgInk,#cfgBlushVal")


def inject_avatar_physics(root):
    """Port official orynnx.org/about/ feel + responsive gravity + secondary
    ear/fringe motion + brow animation + 4-mood smooth expressions."""
    def var(name, expr):
        el(root, "Var", name=name, expression=expr)

    # Defaults correspond to the native editor's var_config.xml.
    for name, val in (
        ("cfgOpen", "0"),
        ("cfgReverse", "1"),
        ("cfgHeadX", "12"),
        ("cfgHeadY", "10"),
        ("cfgGyro", "1"),       # 0=low(0.55x) 1=mid(1.0x) 2=high(1.45x) 3=off(0)
        ("cfgAutoCal", "1"),    # 1=auto-latch neutral pose on wake
        ("cfgInk", "1"),        # 1=Contour outlines on
        ("cfgBlush", "2"),      # 0=off 1=light(0.6) 2=mid(1.0) 3=strong(1.5)
        ("cfgBlink", "1"),      # 1=4.4s auto blink on
        ("cfgHud", "1"),        # 1=full date/weather/steps HUD, 0=minimal clock
        ("cfgBg", "0"),         # 0=star blue 1=twilight purple 2=dusk rose 3=aurora teal
        ("cfgSway", "6"),       # 0..10 log-curve ear/hair sway strength
    ):
        el(root, "Var", name=name, expression=val, const="true")

    var("cfgGyroGain", "ifelse(eq(#cfgGyro,0),0.55,eq(#cfgGyro,1),1,eq(#cfgGyro,2),1.45,0)")
    var("cfgBlushVal", "ifelse(eq(#cfgBlush,0),0,eq(#cfgBlush,1),0.6,eq(#cfgBlush,2),1,1.5)")
    # Level 4 follows the website curve at unit gain.
    var("cfgSwayGain", "pow(1.38,#cfgSway-4)")

    for name in ("dragY3d", "relX3d", "relY3d", "sleepT3d"):
        el(root, "Var", name=name, expression="0", const="true")

    # All layers read one filtered vector. Place the state updates ahead of
    # gravX/Y, after the raw sensor validity check, in MAML evaluation order.
    gravity = root.find("Var[@name='gravX']")
    at = list(root).index(gravity)
    for name in ("cfgGyro", "cfgAutoCal", "cfgReverse", "cfgHeadX", "cfgHeadY", "cfgGyroGain"):
        node = root.find(f"Var[@name='{name}']")
        root.remove(node)
        root.insert(at, node)
        at += 1

    def motion(name, expression):
        nonlocal at
        root.insert(at, ET.Element("Var", name=name, expression=expression))
        at += 1

    # Editor sliders are nonnegative. Centre the default on the original pose.
    motion("headDX", "4*(max(0,min(24,#cfgHeadX))-12)")
    motion("headDY", "4*(max(0,min(14,#cfgHeadY))-10)")
    motion("gyroSign", "ifelse(#cfgReverse,0-1,1)")
    motion("trackingOn", "#gravOn*not(#aod)*not(eq(#cfgGyro,3))")
    motion("newPose", "not(#lastTracking)*#trackingOn")
    motion("lastTracking", "#trackingOn")
    motion("motionDt", "max(0,min(120,#time_sys-#motionTime))")
    motion("motionTime", "#time_sys")
    # Reduce lag during a deliberate turn. Keep fine motion damped at rest.
    motion("inputDelta", "max(abs(#ovGravityX/9.81-#smoothX),abs(#ovGravityZ/9.81-#smoothZ))")
    motion("filterMs", "62-42*min(1,#inputDelta/0.055)")
    motion("followK", "ifelse(#newPose,1,1-pow(2.718281828,0-#motionDt/#filterMs))")
    for axis in "XZ":
        motion("smooth"+axis, f"#smooth{axis}+(#ovGravity{axis}/9.81-#smooth{axis})*#followK")
    # Measure displacement from a stationary anchor so slow pans accumulate.
    motion("moved", "#newPose+#grab+not(#trackingOn)+lt(0.012,max(abs(#smoothX-#anchorX),abs(#smoothZ-#anchorZ)))")
    for axis in "XZ":
        motion("anchor"+axis, f"ifelse(#moved,#smooth{axis},#anchor{axis})")
    motion("stillMs", "ifelse(#moved,0,min(5000,#stillMs+#motionDt))")
    motion("centerK", "ifelse(#newPose,1,lt(950,#stillMs)*(1-pow(2.718281828,0-#motionDt/440)))")
    for axis, output in (("X","gravX"),("Z","gravY")):
        motion("base"+axis, f"#cfgAutoCal*(#base{axis}+(#smooth{axis}-#base{axis})*#centerK)")
        motion("delta"+axis, f"#smooth{axis}-#base{axis}")
        # Continuous dead zone before sensitivity gain suppresses hand tremor.
        d = "#delta"+axis
        root.find(f"Var[@name='{output}']").set("expression",
            f"#gyroSign*#trackingOn*max(0-1,min(1,(max(0,{d}-0.006)+min(0,{d}+0.006))*#cfgGyroGain))")

    for btn in root.findall("Button"):
        bname = btn.attrib.get("name")
        if bname in ("earLeftButton","earRightButton","petButton","cheekButton"):
            btn.set("x",btn.get("x")+"+#headDX")
            btn.set("y",btn.get("y")+"+#headDY")
            if bname.startswith("ear"):
                # Reserve the clock drag region even when the ears move behind it.
                btn.set("y","(#view_height-572)/2+199+max(0,#headDY)")
                btn.set("h","193+min(0,#headDY)")
                btn.set("w",f"min({btn.get('w')},904-({btn.get('x')}))")
            elif bname=="cheekButton":
                btn.set("w","min(423,446-#headDX)")
                btn.set("h","180-max(0,#headDY)")
                btn.find(".//VariableCommand[@name='side']").set("expression","not(lt(#touch_begin_x,669+#headDX))")
        trigs = btn.find("Triggers")
        if trigs is None:
            continue
        if bname in ("dateButton", "powerButton"):
            for trig in trigs.findall("Trigger"):
                if trig.attrib.get("action") == "up":
                    el(trig, "VariableCommand", name="sleepT3d", expression="#time_sys")
        elif bname == "cheekButton":
            for trig in trigs.findall("Trigger"):
                act = trig.attrib.get("action")
                if act == "down":
                    el(trig, "VariableCommand", name="dragY3d", expression="0")
                    el(trig, "VariableCommand", name="relX3d", expression="0")
                    el(trig, "VariableCommand", name="relY3d", expression="0")
                elif act == "move":
                    el(trig, "VariableCommand", name="dragY3d", expression="#touch_y-#touch_begin_y")
                elif act in ("up", "cancel"):
                    # Capture held stretch BEFORE behaviour.py clears grab=0.
                    trig.insert(0, ET.Element("VariableCommand", name="dragY3d", expression="0"))
                    trig.insert(0, ET.Element("VariableCommand", name="relY3d", expression="#rawPullY3d"))
                    trig.insert(0, ET.Element("VariableCommand", name="relX3d", expression="#rawPullX3d"))

    # 2D cheek pull with official soft elliptical tanh saturation.
    var("s3d", "(#side*2-1)")
    var("ce3d", "ifelse(#grab,(#touch_x-#touch_begin_x)/78*#s3d,0)")
    var("pe3d", "ifelse(#grab,(0-(#dragY3d))/78,0)")
    var("den3d", "ifelse(lt(0,#ce3d),0.28,0.17)")
    var("dm3d", "sqrt(pow(#ce3d*0.54/#den3d,2)+pow(#pe3d*0.45/0.16,2))")
    var("dmC3d", "min(#dm3d,4)")
    var("je3d", "ifelse(lt(0.0001,#dm3d),(sinh(#dmC3d)/cosh(#dmC3d))/#dm3d,1)")
    var("rawPullX3d", "ifelse(#grab,#s3d*(0.03+0.54*#ce3d*#je3d),0)")
    var("rawPullY3d", "ifelse(#grab,0.45*#pe3d*#je3d,0)")
    var("bt3d", "min(1,max(0,(#time_sys-#releaseT)/420))")
    var("sp3d", "(1-#bt3d)*(1-#bt3d)*cos(#bt3d*7.5)")
    var("pullX3d", "ifelse(#grab,#rawPullX3d,#relX3d*#sp3d)*#air")
    var("pullY3d", "ifelse(#grab,#rawPullY3d,#relY3d*#sp3d)*#air")

    # Smooth expression envelopes (0..1):
    #   mood 2/3 -> happy (both eyes ^ ^ + brows lift + happy ear flick)
    #   mood 8   -> earLeft tap (screen-left ear fold + screen-left wink)
    #   mood 11  -> earRight tap (screen-right ear fold + screen-right wink)
    #   mood 4   -> curious (head tilt + asymmetric brows + attentive eyes)
    #   mood 5   -> pout (furrowed brows + slight squint)
    var("actDur3d", "ifelse(#ear,560,1250)")
    var("actIn3d", "min(1,max(0,#age/120))")
    var("actOut3d", "min(1,max(0,(#actDur3d-#age)/220))")
    var("actT3d", "ifelse(#active,min(#actIn3d,#actOut3d),0)")
    var("actEnv3d", "#actT3d*#actT3d*(3-2*#actT3d)")
    var("isHappy3d", "eq(#mood,2)+eq(#mood,3)")
    var("isWinkR3d", "eq(#mood,8)")
    var("isWinkL3d", "eq(#mood,11)")
    var("isCur3d", "eq(#mood,4)")
    var("isPout3d", "eq(#mood,5)")
    var("slpT3d", "min(1,max(0,(#time_sys-#sleepT3d)/240))")
    var("slpE3d", "#slpT3d*#slpT3d*(3-2*#slpT3d)")
    var("sleepEnv3d", "ifelse(#sleep,#slpE3d,1-#slpE3d)")
    # Official orynnx.org/about/ blink: 215ms sin^2(pi*t) curve, boosted to 60fps while blinking.
    var("blkT3d", "(#time_sys%4400)/215")
    blk_on = el(root, "Var", name="blkOn3d", expression="#cfgBlink*lt(#blkT3d,1)*not(#aod)")
    bt = el(blk_on, "Trigger", condition="#blkOn3d")
    el(bt, "FrameRateCommand", rate="60")
    el(bt, "FrameRateCommand", rate="12", delay="280",
       delayCondition="not(#aod)*eq(#progress,0)*not(#pulse)*not(#grab)*not(#lightHeld)*not(#waking)")
    var("blink3d", "#cfgBlink*ifelse(lt(#blkT3d,1),sin(3.14159265*#blkT3d)*sin(3.14159265*#blkT3d),0)")
    # avatar-rig.js Spring.step, integrated analytically for variable MAML frame times.
    from math import tau, sqrt
    var("dt3d","min(0.25,max(0,(#time_sys-#prev3d)/1000))")
    var("prev3d","#time_sys")
    def spring(k, target, freq, damp):
        w=tau*freq
        a=w*damp
        b=w*sqrt(1-damp*damp)
        var(k+"D",f"#{k}-({target})")
        var(k+"E",f"pow(2.718281828,0-{a:.7f}*#dt3d)*not(#aod)")
        var(k+"C",f"cos({b:.7f}*#dt3d)*#{k}E")
        var(k+"S",f"sin({b:.7f}*#dt3d)*#{k}E/{b:.7f}")
        var(k,f"({target})+#{k}D*#{k}C+(#{k}V+{a:.7f}*#{k}D)*#{k}S")
        var(k+"V",f"#{k}V*#{k}C-({a:.7f}*#{k}V+{w*w:.7f}*#{k}D)*#{k}S")

    for axis,scale,limit in (("X",1.7,.56),("Y",2.1,.34)):
        var("t"+axis,f"{limit}*sinh(#grav{axis}*{scale})/cosh(#grav{axis}*{scale})*#air")
    spring("yaw3d","#tX+#pullX3d*0.07",5.2,.88)
    spring("pitch3d","#tY-#pullY3d*0.10",5.4,.88)
    spring("gazeX","#tX*0.23+(#tX-#yaw3d)*0.28",6,.9)
    spring("gazeY","#tY*0.32+(#tY-#pitch3d)*0.4",6,.9)
    spring("squeeze","#grab",3.8,.76)
    var("joy","min(1,max(0,#squeeze))")
    var("happy","#actEnv3d*#isHappy3d")
    var("pout","#actEnv3d*#isPout3d*0.68*(1-#joy)")
    var("curious","#actEnv3d*#isCur3d*(1-#joy)")
    var("roll3d","(0-0.075*#yaw3d+0.036*#s3d*#joy-0.052*#curious-0.055*#actEnv3d*(#isWinkL3d-#isWinkR3d))*#air")
    var("posX3d","#headDX/68+0.07*#yaw3d+#pullX3d*0.10")
    # The projected Y axis points up. Reserve chin clearance at maximum pitch.
    var("headShiftY","min(#headDY,max(0,19-56*max(0,#pitch3d+0.045*#happy)))")
    var("posY3d","#pullY3d*0.10-#headShiftY/68")
    for k,angle in zip("xyz",("#pitch3d+0.045*#happy","#yaw3d","#roll3d")):
        var("sn"+k,f"sin({angle})")
        var("cs"+k,f"cos({angle})")
    for axis,row in zip("XYZ",(
        ("#csy*#csz+#sny*#snx*#snz","#sny*#snx*#csz-#csy*#snz","#sny*#csx"),
        ("#csx*#snz","#csx*#csz","0-#snx"),
        ("#csy*#snx*#snz-#sny*#csz","#sny*#snz+#csy*#snx*#csz","#csy*#csx"))):
        for j,value in enumerate(row):
            var(f"r{axis}{j}",value)
    for side,sign,rate in (("L","1",3.35),("R","0-1",2.95)):
        var("sm"+side,f"max(#actEnv3d*#isWink{side}3d,#happy+(1-#happy)*#joy*ifelse(eq(#s3d,{sign}),1,0.28))")
        var("bl"+side,f"max(#blink3d,#sleepEnv3d)*(1-#sm{side})")
        var("op"+side,f"(1-max(#blink3d,#sleepEnv3d))*(1-#sm{side})")
        spring("ear"+side,"#yaw3d",rate,.36)
        spring("tip"+side,"#ear"+side,rate+1.6,.48)
        spring("nod"+side,"#pitch3d",rate+.3,.4)
        var("lagEar"+side+"3d",f"#ear{side}-#yaw3d")
    spring("hair","#yaw3d",2.8,.38)
    spring("ends","#hair",4,.43)
    spring("lift","#pitch3d",3.4,.43)
    var("lagHair3d","#hair-#yaw3d")
    # Boost once per movement, without queuing a delayed 12 Hz command on
    # every sensor event. Keep the boost through the spring and recenter tail.
    var("trackingStep","max(abs(#tX-#lastTX),abs(#tY-#lastTY))")
    var("lastTX","#tX")
    var("lastTY","#tY")
    var("boostLeft","ifelse(#aod,0,lt(0.0007,#trackingStep),380,max(0,#boostLeft-#motionDt))")
    boost=el(root,"Var",name="motionBoost",expression="lt(0,#boostLeft)")
    toggle=el(boost,"Trigger")
    el(toggle,"FrameRateCommand",rate="60",condition="#motionBoost")
    idle="not(#aod)*not(#grab)*not(#lightHeld)*not(#waking)*not(#pulse)*not(#blkOn3d)*not(#active)"
    el(toggle,"FrameRateCommand",rate="12",condition=idle)
    for cmd in root.iter("FrameRateCommand"):
        if cmd.get("rate")=="12":
            attr="delayCondition" if cmd.get("delay") else "condition"
            cmd.set(attr,cmd.get(attr,"1")+"*not(#motionBoost)")

    var("tapBounce3d", "#liveWave*#air")
    var("earFlick3d", "#actEnv3d*#isHappy3d*0.26*#cfgSwayGain*sin(#age*0.022)")
    var("earSleep3d", "#sleepEnv3d*0.14")
    # Positive earBendR3d folds screen-left ear outward; negative earBendL3d folds screen-right ear outward.
    var("earBendR3d", "((#actEnv3d*#isWinkR3d*0.46)+#earSleep3d+#earFlick3d+#tapBounce3d*0.24*#cfgSwayGain+max(0-0.44,min(0.44,#lagEarR3d))*0.40*#cfgSwayGain)*#air")
    var("earBendL3d", "(0-(#actEnv3d*#isWinkL3d*0.46)-#earSleep3d-#earFlick3d-#tapBounce3d*0.24*#cfgSwayGain+max(0-0.44,min(0.44,#lagEarL3d))*0.40*#cfgSwayGain)*#air")
    var("fringeSway3d", "(max(0-0.40,min(0.40,#lagHair3d))*0.60+#pullX3d*0.22+#tapBounce3d*0.28)*#cfgSwayGain*#air")



def iris_table():
    # MGL2 texture upload can crash under ARM translation. Embed the indexed
    # atlas in GLSL, cropping the uniform sclera and keeping the original palette.
    import numpy as np
    im = Image.open(HERE/"parts/iris.png").convert("RGB").resize((128,128),Image.Resampling.NEAREST)
    px = np.array(im)
    palette = [im.getpixel((0,y)) for y in (0,127)]
    palette += sorted(set(map(tuple,px.reshape(-1,3)))-set(palette))
    assert len(palette)==7
    idx = np.zeros((128,128),dtype=np.int64)
    for i,c in enumerate(palette):
        idx[(px==c).all(2)] = i
    rows = idx[22:102,40:80].reshape(-1,10) @ (1 << (3*np.arange(10)))
    colors = ",".join("vec3(%d,%d,%d)"%c for c in palette)
    values = ",".join(str(x)+"u" for x in rows)
    return f"const vec3 colors[7]=vec3[7]({colors});const uint rows[320]=uint[320]({values});"


def compact_glsl(path):
    """Strip comments and excess whitespace for MGL2's shader loader."""
    raw = path.read_text(encoding="utf-8").replace("\r\n", "\n").splitlines()
    if "ATLAS" in raw:
        raw[raw.index("ATLAS")]=iris_table()
    if any("PROJECT" in line for line in raw):
        raw.insert(2,"uniform vec4 X;uniform vec4 Y;uniform vec4 Z;")
        project = """vec4 h=vec4(p,1.);
 vec3 r=vec3(dot(X,h),dot(Y,h),dot(Z,h));
 vec2 xy=vec2(669.,423.)+68.*vec2(r.x,-r.y);
 gl_Position=vec4(xy.x/452.-1.,1.-xy.y/286.,-r.z*.03,1.);"""
        raw=[line.replace("PROJECT",project) for line in raw]
    lines = [line.split("//", 1)[0].strip() for line in raw]
    lines = [line for line in lines if line]
    assert lines[0] == "#version 300 es"
    body = "\n".join(lines[1:])
    body = re.sub(r"\s*([=+\-*/<>,;(){}\[\]])\s*", r"\1", body)
    body = re.sub(r"\s+", " ", body).strip()
    return (lines[0] + "\n" + body + "\n").encode("ascii")


def patch_2d_and_attach_gl(root):
    removed_sky = 0
    removed_portrait = 0
    found_night = False
    for node in list(root):
        if node.tag != "Image":
            continue
        src = node.attrib.get("src", "")
        src_exp = node.attrib.get("srcExp", "")
        if src == "sky_motion.png":
            root.remove(node)
            removed_sky += 1
        elif "fox_" in src_exp or "shadow_" in src_exp:
            root.remove(node)
            removed_portrait += 1
        elif src == "dream.png":
            # Preserve AOD clock centering and the existing burn-in drift.
            for axis in "xy":
                node.set(axis,node.get(axis)+"+#headD"+axis.upper()+"*0.45")
        elif src == "night.png":
            node.attrib["alpha"] = "255*#dim"
            found_night = True

    assert removed_sky == 1, f"Expected 1 sky_motion layer, removed {removed_sky}"
    assert removed_portrait == 2, f"Expected 2 portrait layers, removed {removed_portrait}"
    assert found_night, "Missing night.png layer"

    root.find("Button[@name='powerButton']").attrib.update(x="210",w="90")
    inject_avatar_physics(root)

    ext = root.find("ExternalCommands")
    assert ext is not None, "Missing ExternalCommands"
    for trig in ext.findall("Trigger"):
        action = trig.attrib.get("action")
        if action == "enterAod":
            for k in ("dragY3d", "relX3d", "relY3d", "cfgOpen"):
                el(trig, "VariableCommand", name=k, expression="0")
            el(trig, "VariableCommand", name="lastTracking", expression="0")
            el(trig, "GLCommand", target=GL_NAME, command="scenePause",
               delay="730", delayCondition="#aod*eq(#progress,1)")
        elif action == "pause":
            for k in ("dragY3d", "relX3d", "relY3d", "cfgOpen"):
                el(trig, "VariableCommand", name=k, expression="0")
            el(trig, "VariableCommand", name="lastTracking", expression="0")
            el(trig, "GLCommand", target=GL_NAME, command="scenePause")
        elif action in ("exitAod", "resume", "play"):
            el(trig, "VariableCommand", name="lastTracking", expression="0")
            el(trig, "GLCommand", target=GL_NAME, command="sceneResume",
               condition="not(#aod)")
        elif action == "init":
            el(trig, "VariableCommand", name="lastTracking", expression="0")

    # Apply #cfgHud visibility gating (all settings are edited natively via var_config.xml).
    for node in root:
        if node.tag in ("DateTime", "Text", "Image"):
            src = node.attrib.get("src", "")
            texp = node.attrib.get("textExp", "")
            if (
                node.tag == "DateTime"
                or src == "walk.png"
                or "ovTemperature" in texp
                or "ovSteps" in texp
            ):
                vis = node.attrib.get("visibility", "")
                node.attrib["visibility"] = f"({vis})*#cfgHud" if vis else "#cfgHud"

    gl = el(
        root, "GLScene",
        name=GL_NAME,
        x="0",
        y="(#view_height-572)/2+0",
        w="904",
        h="572",
        frameRate="60",
        viewType="texture",bufferScale="1.0",
        transparent="false",
        layerType="bottom",
        depthFormat="depth24",
        visibility="not(#aod)*lt(#dim,1)",
    )
    el(gl, "Camera", name="cam", fov="60", nearClip="0.1", farClip="100",
       eye="0,0,3", center="0,0,0", up="0,1,0")


    for sname, vf, ff in (
        ("lidPaint","shaders/lid.vert","shaders/lid.frag"),
        ("skyPaint", "shaders/sky.vert", "shaders/sky.frag"),
        ("inkPaint", "shaders/ink.vert", "shaders/ink.frag"),
        ("inkPartPaint", "shaders/ink_part.vert", "shaders/ink.frag"),
        ("toonPaint", "shaders/paint.vert", "shaders/paint.frag"),
        ("partPaint", "shaders/part.vert", "shaders/paint.frag"),
        ("browPaint", "shaders/brow.vert", "shaders/paint.frag"),
        ("eyePaint", "shaders/eye.vert", "shaders/eye.frag"),
    ):
        el(gl, "Shader", name=sname, vertex=vf, fragment=ff)

    def make_mat(name, shader, cull="none", dt="true", dw="true"):
        return el(gl, "RenderMaterial", name=name, shader=shader, enableBlend="false",
                  enableDepthTest=dt, enableDepthWrite=dw, cull=cull, depthFunc="lequal")

    sky_mat = make_mat("sky", "skyPaint", "none", "false", "false")
    uniform(sky_mat, "uBg", "float4", "#backDX,#backDY,#cfgBg,0")

    # Body + cheek fans + skull + nose + lids (official cheekPull + ink back-off)
    ink_body = make_mat("inkBody", "inkPaint", "back")
    live_uniforms(ink_body)
    toon_body = make_mat("toonBody", "toonPaint", "none")
    live_uniforms(toon_body)

    # Animated ears & bangs (secondary pivot bending, locked outline shells)
    for mname, sh, cull, part_exp in (
        ("earR", "partPaint", "none", "#earBendR3d,0-1"),
        ("inkEarR", "inkPartPaint", "back", "#earBendR3d,0-1"),
        ("earL", "partPaint", "none", "#earBendL3d,1"),
        ("inkEarL", "inkPartPaint", "back", "#earBendL3d,1"),
        ("fringe", "partPaint", "none", "#fringeSway3d,0"),
        ("inkFringe", "inkPartPaint", "back", "#fringeSway3d,0"),
    ):
        m = make_mat(mname, sh, cull)
        live_uniforms(m, not mname.startswith("ink"))

        if mname.lower().endswith("fringe"):
            lag = "#ends-#hair"
            nod = "#lift-#pitch3d"
        else:
            side = mname[-1]
            lag = f"#tip{side}-#ear{side}"
            nod = f"#nod{side}-#pitch3d"
        uniform(m,"uPart","float4",part_exp+f",max(0-0.42,min(0.42,{lag}))*#cfgSwayGain,max(0-0.32,min(0.32,{nod}))*#cfgSwayGain")

    # The website names the positive X eye L. The legacy brow material names are reversed.
    for side,ox,brow in (("L","0.8842105","browR"),("R","0-0.8842105","browL")):
        up,worry = ("0","#curious") if side=="L" else ("#curious","0")
        sm,bl,op = "#sm"+side,"#bl"+side,"#op"+side
        m=make_mat(brow,"browPaint")
        projection(m)
        uniform(m,"A","float4",f"{up},#pout,{worry}*0.8,{sm}")
        m=make_mat("lid"+side,"lidPaint")
        projection(m)
        uniform(m,"A","float4",f"{bl},{bl}*(1-{bl}),{sm},{sm}*(1-{sm})")
        uniform(m,"B","float4",f"0.32*{up}*{op},#pout*{op},0.42*{worry}*{op},0")
        m=make_mat("eye"+side,"eyePaint")
        projection(m)
        sign="0-0.54" if side=="L" else "0.54"
        uniform(m,"gaze","float4",f"{ox},{sign}*max(0-0.21,min(0.21,#gazeX)),0-0.66*max(0-0.15,min(0.15,#gazeY)),0")


    el(gl, "Primitive", name="bgQuad", glb="bg-quad.glb")
    for index in ALL_PARTS:
        el(gl, "Primitive", name=f"part{index:02d}", glb=f"mesh-{index:02d}.glb")

    rp = el(gl, "RenderPass", name="mainPass")
    el(rp, "Painter", material="sky", primitive="bgQuad")
    for index in TOON_BODY:
        el(rp, "Painter", material="toonBody", primitive=f"part{index:02d}")
    el(rp, "Painter", material="earR", primitive=f"part{EAR_R:02d}")
    el(rp, "Painter", material="earL", primitive=f"part{EAR_L:02d}")
    el(rp, "Painter", material="fringe", primitive=f"part{FRINGE:02d}")
    el(rp, "Painter", material="browR", primitive=f"part{BROW_R:02d}")
    el(rp, "Painter", material="browL", primitive=f"part{BROW_L:02d}")
    el(rp, "Painter", material="eyeL", primitive=f"part{EYE_L:02d}")
    el(rp, "Painter", material="eyeR", primitive=f"part{EYE_R:02d}")
    el(rp,"Painter",material="lidL",primitive="part19")
    el(rp,"Painter",material="lidR",primitive="part20")
    for index in INK_BODY:
        el(rp, "Painter", material="inkBody", primitive=f"part{index:02d}")
    el(rp, "Painter", material="inkEarR", primitive=f"part{INK_EAR_R:02d}")
    el(rp, "Painter", material="inkEarL", primitive=f"part{INK_EAR_L:02d}")
    el(rp, "Painter", material="inkFringe", primitive=f"part{INK_FRINGE:02d}")


def assets_2d():
    yield from ("sky", "dream", "colon", "cast_colon", "bolt_day", "bolt_night", "walk")
    for n in range(10):
        yield from (f"cast_{n}", f"h{n}", f"m{n}")
    for _, pose in glass_states():
        yield pose + "separator"
        for n in range(10):
            for slot in ("00", "01", "10", "11"):
                yield f"{pose}crystal{slot}_{n}"


def build(preview_light=None, preview_dark=None):
    write_bg_quad_glb(BG_GLB)
    Image.new("RGB", (904, 572), (0, 0, 0)).save(NIGHT_OLED)
    root = legacy_make.make_root(adjustable_rings=True)
    # Critical: MAML's clearCanvas="true" calls drawColor(0, CLEAR) on the
    # hardware-accelerated InnerView, punching a black hole over GLScene.
    root.attrib["clearCanvas"] = "false"
    root.insert(0, binders())
    patch_2d_and_attach_gl(root)

    # Drop unused 2D sprite calculations, keeping all names consumed by
    # the live rig, gesture handlers, transitions and the settings editor.
    for key in ("faceIndex","pose","idle","earStage","cheekPose","portraitScaleX",
                "portraitScaleY","portraitAngle","liveAngle","liveDir","dragAngle"):
        node=root.find(f"Var[@name='{key}']")
        if node is not None and not re.search(r"#"+key+r"\b",ET.tostring(root,encoding="unicode")):
            root.remove(node)
    ET.indent(root)
    xml = ET.tostring(root, encoding="utf-8", xml_declaration=True)
    OUT_XML.write_bytes(xml)

    light_path = Path(preview_light) if preview_light else HERE / "full-preview-light.png"
    dark_path = Path(preview_dark) if preview_dark else HERE / "full-preview-dark.png"
    if not light_path.exists() or not dark_path.exists():
        raise FileNotFoundError("Capture both native 904x572 previews before packaging")

    art = ROOT_DIR / "art"
    var_config_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<WidgetConfig version="1">\n'
        '  <SeekBar name="cfgRing" displayTitle="镜头圈间距 (0近 2标准 4远)" default="2" from="0" to="4" />\n'
        '  <SeekBar name="cfgHeadX" displayTitle="头部左右位置 (12居中)" default="12" from="0" to="24" />\n'
        '  <SeekBar name="cfgHeadY" displayTitle="头部上下位置 (10原位)" default="10" from="0" to="14" />\n'
        '  <OnOff name="cfgReverse" displayTitle="反向陀螺仪" default="1" />\n'
        '  <SeekBar name="cfgGyro" displayTitle="陀螺仪灵敏度 (0低 1中 2高 3关)" default="1" from="0" to="3" />\n'
        '  <OnOff name="cfgAutoCal" displayTitle="唤醒校准与停稳自动回正" default="1" />\n'
        '  <OnOff name="cfgInk" displayTitle="描线轮廓" default="1" />\n'
        '  <SeekBar name="cfgBlush" displayTitle="腮红浓度 (0无 1淡 2中 3浓)" default="2" from="0" to="3" />\n'
        '  <OnOff name="cfgBlink" displayTitle="自动眨眼" default="1" />\n'
        '  <OnOff name="cfgHud" displayTitle="显示日期天气与步数" default="1" />\n'
        '  <SeekBar name="cfgBg" displayTitle="背景主题 (0星眠蓝 1暮色紫 2暖霞粉 3极夜青)" default="0" from="0" to="3" />\n'
        '  <SeekBar name="cfgSway" displayTitle="耳发晃动强度 (对数曲线 0-10)" default="6" from="0" to="10" />\n'
        '</WidgetConfig>\n'
    ).encode("utf-8")
    staging = OUT_MRC.with_suffix(".mrc.tmp")
    with ZipFile(staging, "w", ZIP_DEFLATED, compresslevel=6) as z:
        z.writestr("manifest.xml", xml)
        z.writestr("var_config.xml", var_config_xml)
        z.write(light_path, "preview/preview_light.png")
        z.write(dark_path, "preview/preview_dark.png")
        for name in ("Glasmio-LICENSE.txt", "NOTICE.txt"):
            z.write(ROOT_DIR / name, name)
        for shader in SHADERS:
            program = compact_glsl(HERE / "shaders" / shader)
            assert len(program) < (6200 if shader=="eye.frag" else 1024), (shader, len(program))
            z.writestr(f"shaders/{shader}", program)
        z.write(BG_GLB, "bg-quad.glb")
        for index in ALL_PARTS:
            folder = HERE / "parts" / ("mobile" if index in MOBILE_PARTS else "")
            z.write(folder / f"mesh-{index:02d}.glb", f"mesh-{index:02d}.glb")
        z.write(NIGHT_OLED, "night.png")
        for stem in assets_2d():
            z.write(art / (stem + ".png"), stem + ".png")

    staging.replace(OUT_MRC)
    print(f"{OUT_MRC} bytes={OUT_MRC.stat().st_size}")
    return OUT_MRC


if __name__ == "__main__":
    build()
