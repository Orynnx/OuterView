"""Build the full pure-MRC 3D Orynnx rear-screen wallpaper.

Features:
    - Layer 0 (bottom): GLScene (viewType="texture", layerType="bottom") draws
      the exact procedural silk-wave sky backdrop (matching optics.py with
      #backDX/#backDY parallax) followed by the real-time MGL2 3D Orynnx head
      (all 21 split parts from the official gltfpack GLB, including all 7
      Contour #1E2141 inverted-hull ink outlines, linear->sRGB toon shading,
      independent left/right flat cel eyes with smooth eyelid blink/smile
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
import simulate as sim  # noqa: E402

INK_BODY = (0, 3, 4, 5)          # Ink_outline, Cheek_fan_R/L, Rear_swept_coat
TOON_BODY = (9, 10, 11, 13, 18, 19, 20)  # Cheek_fan, Rear_coat, Skull, Nose, Lids
EAR_R, INK_EAR_R = 7, 1          # Screen-left (-X) Pinna_R
EAR_L, INK_EAR_L = 8, 2          # Screen-right (+X) Pinna_L
FRINGE, INK_FRINGE = 12, 6       # Bangs
BROW_R, BROW_L = 16, 17          # 16=+X (screen right), 17=-X (screen left)
EYE_L, EYE_R = 14, 15            # 14=+X (screen right), 15=-X (screen left)
ALL_PARTS = (0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20)
SHADERS = (
    "sky.vert", "sky.frag",
    "ink.vert", "ink.frag",
    "ink_part.vert",
    "paint.vert", "paint.frag",
    "part.vert",
    "brow.vert",
    "eye.vert", "eye.frag",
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


def live_uniforms(material, include_pull=True):
    uniform(material, "uMotion", "float4", "#gravX,#gravY,#posX3d,#posY3d")
    if include_pull:
        uniform(material, "uPull", "float4", "#pullX3d,#pullY3d,#s3d,#liveWave*#air")
    uniform(material, "uRot", "float4", "cos(#yaw3d),sin(#yaw3d),cos(#pitch3d),sin(#pitch3d)")
    uniform(material, "uRoll", "float4", "cos(#roll3d),sin(#roll3d),#cfgInk,#cfgBlushVal")


def inject_avatar_physics(root):
    """Port official orynnx.org/about/ feel + responsive gravity + secondary
    ear/fringe motion + brow animation + 4-mood smooth expressions."""
    def var(name, expr):
        el(root, "Var", name=name, expression=expr)

    # Interactive settings variables (live in-wallpaper panel).
    for name, val in (
        ("cfgOpen", "0"),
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
    # Perceptual log-curve gain: cfgSway=0 -> 0.25x, 6 -> 1.73x, 10 -> 6.27x.
    var("cfgSwayGain", "0.25*pow(1.38,#cfgSway)")

    for name in ("dragY3d", "relX3d", "relY3d", "sleepT3d", "gravBaseX3d", "gravBaseZ3d",
                 "lagYawPrev3d", "lagYawImp3d", "lagYawT3d"):
        el(root, "Var", name=name, expression="0", const="true")
    # Start gravCal3d at 1 so gravReady3d always begins at 0 on XML parse;
    # init/resume/play/exitAod clear it to 0 to guarantee a fresh 0->1 trigger edge.
    el(root, "Var", name="gravCal3d", expression="1", const="true")

    # Wake-up gravity calibration: latch the very first valid gravity sample
    # after init / resume / exitAod as the neutral center (0,0), so holding
    # the phone at any comfortable angle looks straight at the user!
    grav_ready = el(
        root, "Var", name="gravReady3d",
        expression="lt(0.04,abs(#ovGravityX)+abs(#ovGravityY)+abs(#ovGravityZ))*not(#gravCal3d)*not(#aod)"
    )
    lat = el(grav_ready, "Trigger", condition="#gravReady3d")
    el(lat, "VariableCommand", name="gravBaseX3d", expression="#ovGravityX/9.81")
    el(lat, "VariableCommand", name="gravBaseZ3d", expression="#ovGravityZ/9.81")
    el(lat, "VariableCommand", name="gravCal3d", expression="1")

    # Rewire base gravX/gravY (used by sky, glass, head, eyes, ears, fringe)
    # to be RELATIVE to the latched wake-up pose (clamped to [-1, 1]) and
    # scaled by cfgGyroGain (without affecting raw gravBaseX3d/Z3d storage).
    for node in root.findall("Var"):
        if node.attrib.get("name") == "gravX":
            node.attrib["expression"] = "#gravOn*max(0-1,min(1,(#ovGravityX/9.81-#gravBaseX3d)*#cfgGyroGain))"
        elif node.attrib.get("name") == "gravY":
            node.attrib["expression"] = "#gravOn*max(0-1,min(1,(#ovGravityZ/9.81-#gravBaseZ3d)*#cfgGyroGain))"

    for btn in root.findall("Button"):
        bname = btn.attrib.get("name")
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
    var("ce3d", "ifelse(#grab,(#touch_x-#touch_begin_x)/150*#s3d,0)")
    var("pe3d", "ifelse(#grab,(0-(#dragY3d))/150,0)")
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
    # Independent left/right eye closure (R = screen left mesh-15, L = screen right mesh-14).
    var("joyEnvR3d", "min(1,max(#blink3d,max(#sleepEnv3d,max(#actEnv3d*(#isHappy3d+#isWinkR3d),#actEnv3d*#isPout3d*0.32))))")
    var("joyEnvL3d", "min(1,max(#blink3d,max(#sleepEnv3d,max(#actEnv3d*(#isHappy3d+#isWinkL3d),#actEnv3d*#isPout3d*0.32))))")

    # Slightly more sensitive gyro/gravity tracking (yaw +-35.5 deg, pitch +-22 deg).
    var("gxC3d", "max(0-4,min(4,#gravX*2.3))")
    var("gyC3d", "max(0-4,min(4,#gravY*2.7))")
    var("yaw3d", "(0.62*sinh(#gxC3d)/cosh(#gxC3d)+#pullX3d*0.08)*#air")
    var("pitch3d", "(0.38*sinh(#gyC3d)/cosh(#gyC3d)-#pullY3d*0.10+0.045*#actEnv3d*#isHappy3d)*#air")
    var("curTilt3d", "#actEnv3d*#isCur3d*0.16")
    var("winkTilt3d", "#actEnv3d*(#isWinkL3d-#isWinkR3d)*0.07")
    var("roll3d", "(0-0.08*#yaw3d+0.04*#s3d*#grab+#curTilt3d+#winkTilt3d)*#air")
    var("posX3d", "(0.07*#yaw3d+#pullX3d*0.10)*#air")
    var("posY3d", "(#pullY3d*0.10)*#air")

    # Official orynnx.org/about/ underdamped spring-lag secondary physics:
    #   Ear_L/R: freq = 3.15 +/- 0.2 Hz, damping = 0.36 (clamp +-0.44, weight 0.57)
    #   Hair_Front/Fork: freq = 2.8 Hz, damping = 0.38 (clamp +-0.40, weight 0.60)
    # Zero idle self-sway: exp(-alpha*dt) decays cleanly to 0 when head is still.
    var("lagDt3d", "min(1.5,max(0,(#time_sys-#lagYawT3d)/1000))")
    var("lagEarR3d", "#lagYawImp3d*pow(2.718281828,0-6.67*#lagDt3d)*cos(17.3*#lagDt3d)")
    var("lagEarL3d", "#lagYawImp3d*pow(2.718281828,0-7.58*#lagDt3d)*cos(19.6*#lagDt3d)")
    var("lagHair3d", "#lagYawImp3d*pow(2.718281828,0-6.68*#lagDt3d)*cos(16.27*#lagDt3d)")
    gx_step = el(root, "Var", name="gxStep3d", expression="int(#yaw3d*18)")
    gt = el(gx_step, "Trigger", condition="not(#aod)")
    el(gt, "VariableCommand", name="lagYawImp3d",
       expression="max(0-0.85,min(0.85,#lagHair3d+(#lagYawPrev3d-#yaw3d)))")
    el(gt, "VariableCommand", name="lagYawPrev3d", expression="#yaw3d")
    el(gt, "VariableCommand", name="lagYawT3d", expression="#time_sys")
    el(gt, "FrameRateCommand", rate="60")
    el(gt, "FrameRateCommand", rate="12", delay="700",
       delayCondition="not(#aod)*eq(#progress,0)*not(#pulse)*not(#grab)*not(#lightHeld)*not(#waking)")

    var("tapBounce3d", "#liveWave*#air")
    var("earFlick3d", "#actEnv3d*#isHappy3d*0.26*#cfgSwayGain*sin(#age*0.022)")
    var("earSleep3d", "#sleepEnv3d*0.14")
    # Positive earBendR3d folds screen-left ear outward; negative earBendL3d folds screen-right ear outward.
    var("earBendR3d", "((#actEnv3d*#isWinkR3d*0.46)+#earSleep3d+#earFlick3d+#tapBounce3d*0.24*#cfgSwayGain+max(0-0.44,min(0.44,#lagEarR3d))*0.57*#cfgSwayGain)*#air")
    var("earBendL3d", "(0-(#actEnv3d*#isWinkL3d*0.46)-#earSleep3d-#earFlick3d-#tapBounce3d*0.24*#cfgSwayGain+max(0-0.44,min(0.44,#lagEarL3d))*0.57*#cfgSwayGain)*#air")
    var("fringeSway3d", "(max(0-0.40,min(0.40,#lagHair3d))*0.60+#pullX3d*0.22+#tapBounce3d*0.28)*#cfgSwayGain*#air")

    # Independent eyebrows: lift on happy, asymmetric on curious, furrowed on pout/cheek drag.
    var("dragAmt3d", "min(sqrt(#pullX3d*#pullX3d+#pullY3d*#pullY3d)*3.2,1)")
    var("browYR3d", "(#actEnv3d*(#isHappy3d*0.11+#isCur3d*0.15-#isPout3d*0.09-#isWinkL3d*0.06)-#sleepEnv3d*0.05-#dragAmt3d*lt(0,#s3d)*0.05)*#air")
    var("browYL3d", "(#actEnv3d*(#isHappy3d*0.11-#isCur3d*0.06-#isPout3d*0.09-#isWinkR3d*0.06)-#sleepEnv3d*0.05-#dragAmt3d*lt(#s3d,0)*0.05)*#air")
    var("browTiltR3d", "(#actEnv3d*(#isHappy3d*0.14+#isCur3d*0.22-#isPout3d*0.26)-#dragAmt3d*0.10)*#air")
    var("browTiltL3d", "(0-#actEnv3d*(#isHappy3d*0.14-#isCur3d*0.14-#isPout3d*0.26)+#dragAmt3d*0.10)*#air")


def compact_glsl(path):
    """Strip comments and excess whitespace for MGL2's shader loader."""
    raw = path.read_text(encoding="utf-8").replace("\r\n", "\n").splitlines()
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
        elif src == "night.png":
            node.attrib["alpha"] = "255*#dim"
            found_night = True

    assert removed_sky == 1, f"Expected 1 sky_motion layer, removed {removed_sky}"
    assert removed_portrait == 2, f"Expected 2 portrait layers, removed {removed_portrait}"
    assert found_night, "Missing night.png layer"

    inject_avatar_physics(root)

    ext = root.find("ExternalCommands")
    assert ext is not None, "Missing ExternalCommands"
    for trig in ext.findall("Trigger"):
        action = trig.attrib.get("action")
        if action == "enterAod":
            for k in ("dragY3d", "relX3d", "relY3d", "cfgOpen", "lagYawImp3d", "lagYawT3d"):
                el(trig, "VariableCommand", name=k, expression="0")
            el(trig, "VariableCommand", name="gravCal3d", expression="1")
            el(trig, "GLCommand", target=GL_NAME, command="scenePause",
               delay="730", delayCondition="#aod*eq(#progress,1)")
        elif action == "pause":
            for k in ("dragY3d", "relX3d", "relY3d", "cfgOpen", "lagYawImp3d", "lagYawT3d"):
                el(trig, "VariableCommand", name=k, expression="0")
            el(trig, "VariableCommand", name="gravCal3d", expression="1")
            el(trig, "GLCommand", target=GL_NAME, command="scenePause")
        elif action in ("exitAod", "resume", "play"):
            el(trig, "VariableCommand", name="gravCal3d", expression="0", condition="#cfgAutoCal")
            el(trig, "GLCommand", target=GL_NAME, command="sceneResume",
               condition="not(#aod)")
        elif action == "init":
            el(trig, "VariableCommand", name="gravCal3d", expression="0", condition="#cfgAutoCal")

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
        frameRate="30",
        viewType="texture",
        transparent="false",
        layerType="bottom",
        depthFormat="depth24",
        visibility="not(#aod)*lt(#dim,1)",
    )
    el(gl, "Camera", name="cam", fov="60", nearClip="0.1", farClip="100",
       eye="0,0,3", center="0,0,0", up="0,1,0")

    for sname, vf, ff in (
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
        ("earR", "partPaint", "none", "#earBendR3d,0,-1,0"),
        ("inkEarR", "inkPartPaint", "back", "#earBendR3d,0,-1,0"),
        ("earL", "partPaint", "none", "#earBendL3d,0,1,0"),
        ("inkEarL", "inkPartPaint", "back", "#earBendL3d,0,1,0"),
        ("fringe", "partPaint", "none", "0,#fringeSway3d,0,1"),
        ("inkFringe", "inkPartPaint", "back", "0,#fringeSway3d,0,1"),
    ):
        m = make_mat(mname, sh, cull)
        live_uniforms(m)
        uniform(m, "uPart", "float4", part_exp)

    # Independent eyebrows (16=+X screen right, 17=-X screen left)
    for mname, px, by, bt in (
        ("browR", "0.87", "#browYR3d", "#browTiltR3d"),
        ("browL", "-0.87", "#browYL3d", "#browTiltL3d"),
    ):
        m = make_mat(mname, "browPaint", "none")
        live_uniforms(m)
        uniform(m, "uBrow", "float4", f"{px},{by},{bt},0")

    # Independent left/right eyes (14=+X screen right Eye_L, 15=-X screen left Eye_R)
    for mname, ox, joy in (
        ("eyeL", "0.8842105", "#joyEnvL3d"),
        ("eyeR", "-0.8842105", "#joyEnvR3d"),
    ):
        m = make_mat(mname, "eyePaint", "none")
        live_uniforms(m)
        uniform(m, "uJoy", "float", joy)
        el(m, "Uniform", name="uOffset", type="float3", value=f"{ox},-0.5368421,0.9684210")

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


def build_previews(light_path, dark_path):
    art = ROOT_DIR / "art"
    saved = sim.v.copy()
    full_imgs = {s + ".png": Image.open(art / (s + ".png")).convert("RGBA") for s in legacy_make.assets()}
    preview_root = legacy_make.make_root()
    preview_root.insert(0, binders())
    sim.load(preview_root, full_imgs)
    sim.example_data()
    sim.frame().save(light_path)
    sim.switch("enterAod")
    sim.tick(850)
    sim.frame().save(dark_path)
    sim.v.update(saved)


def build(preview_light=None, preview_dark=None):
    write_bg_quad_glb(BG_GLB)
    Image.new("RGB", (904, 572), (0, 0, 0)).save(NIGHT_OLED)
    root = legacy_make.make_root()
    # Critical: MAML's clearCanvas="true" calls drawColor(0, CLEAR) on the
    # hardware-accelerated InnerView, punching a black hole over GLScene.
    root.attrib["clearCanvas"] = "false"
    root.insert(0, binders())
    patch_2d_and_attach_gl(root)

    ET.indent(root)
    xml = ET.tostring(root, encoding="utf-8", xml_declaration=True)
    OUT_XML.write_bytes(xml)

    light_path = Path(preview_light) if preview_light else HERE / "full-preview-light.png"
    dark_path = Path(preview_dark) if preview_dark else HERE / "full-preview-dark.png"
    if not preview_light or not preview_dark:
        build_previews(light_path, dark_path)

    art = ROOT_DIR / "art"
    var_config_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<WidgetConfig version="1">\n'
        '  <SeekBar name="cfgGyro" displayTitle="陀螺仪灵敏度 (0低 1中 2高 3关)" default="1" from="0" to="3" />\n'
        '  <OnOff name="cfgAutoCal" displayTitle="唤醒自动校准中值" default="1" />\n'
        '  <OnOff name="cfgInk" displayTitle="描线轮廓" default="1" />\n'
        '  <SeekBar name="cfgBlush" displayTitle="腮红浓度 (0无 1淡 2中 3浓)" default="2" from="0" to="3" />\n'
        '  <OnOff name="cfgBlink" displayTitle="自动眨眼" default="1" />\n'
        '  <OnOff name="cfgHud" displayTitle="显示日期天气与步数" default="1" />\n'
        '  <SeekBar name="cfgBg" displayTitle="背景主题 (0星眠蓝 1暮色紫 2暖霞粉 3极夜青)" default="0" from="0" to="3" />\n'
        '  <SeekBar name="cfgSway" displayTitle="耳发晃动强度 (对数曲线 0-10)" default="6" from="0" to="10" />\n'
        '</WidgetConfig>\n'
    ).encode("utf-8")
    with ZipFile(OUT_MRC, "w", ZIP_DEFLATED, compresslevel=6) as z:
        z.writestr("manifest.xml", xml)
        z.writestr("var_config.xml", var_config_xml)
        z.write(light_path, "preview/preview_light.png")
        z.write(dark_path, "preview/preview_dark.png")
        for name in ("Glasmio-LICENSE.txt", "NOTICE.txt"):
            z.write(ROOT_DIR / name, name)
        for shader in SHADERS:
            program = compact_glsl(HERE / "shaders" / shader)
            assert len(program) < 1024, (shader, len(program))
            z.writestr(f"shaders/{shader}", program)
        z.write(BG_GLB, "bg-quad.glb")
        for index in ALL_PARTS:
            z.write(HERE / "parts" / f"mesh-{index:02d}.glb", f"mesh-{index:02d}.glb")
        z.write(NIGHT_OLED, "night.png")
        for stem in assets_2d():
            z.write(art / (stem + ".png"), stem + ".png")

    print(f"{OUT_MRC} bytes={OUT_MRC.stat().st_size}")
    return OUT_MRC


if __name__ == "__main__":
    build()
