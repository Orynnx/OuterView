"""Build the experimental pure-MRC MGL2 real-time Orynnx head.

The official gltfpack avatar is pre-split into single-primitive, float GLBs;
this builder adds the native GLScene, the two GLSL programs, the stable MAML
gravity/touch state machine and packages everything as one ordinary wallpaper.
Run from any directory: python wallpaper/Orynnx/mgl/build_probe.py
"""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
from xml.etree import ElementTree as ET
import re
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from behaviour import timeline, controls  # noqa: E402
from bindings import portable_bindings  # noqa: E402

TOON = (7, 8, 9, 10, 11, 12, 13, 16, 17, 18, 19, 20)
EYES = (14, 15)


def el(parent, tag, **attrs):
    return ET.SubElement(parent, tag, {k: str(v) for k, v in attrs.items()})


def uniform(parent, name, kind, expression):
    el(parent, "Uniform", name=name, type=kind, valueExp=expression)


def live_uniforms(material):
    # Important native quirk: an active *scalar* uniform in the vertex stage
    # crashes MGL2's arm64 library in the translated emulator. Vector uniforms
    # are stable, so pack all live values into two float4s.
    uniform(material, "uMotion", "float4", "#gravX,#gravY,#faceDX,#faceDY")
    # x: side -1 left / +1 right; y: signed grip/pull; z: tap wave; w: seconds
    # Parenthesize the first expression: bare "#side*2-1" in this multi-expression
    # slot crashes the native setter; "(#side*2-1)" evaluates correctly.
    uniform(material, "uTouch", "float4", "(#side*2-1),#grip,#liveWave*#air,#time_sys*0.001")
    # Trigonometry is evaluated once per frame by MAML and packed as
    # cos(yaw), sin(yaw), cos(pitch), sin(pitch). This keeps the vertex program
    # small enough for the native ARM-translated GLSL loader to stay stable.
    yaw = "(#gravX*.244346+(#side*2-1)*#grip*.012)"
    pitch = "(#gravY*.15708)"
    uniform(material, "uRot", "float4", f"cos{yaw},sin{yaw},cos{pitch},sin{pitch}")


def manifest():
    root = ET.Element(
        "Widget", version="1", type="awesome", screenWidth="904", scaleByDensity="false",
        frameRate="0", useVariableUpdater="DateTime.Minute,Battery", clearCanvas="true",
    )
    root.insert(0, portable_bindings())
    timeline(root)
    controls(root)

    gl = el(root, "GLScene", name="liveHeadGL", x="0", y="0", w="904", h="572",
            frameRate="30", transparent="false", depthFormat="depth24")
    # MGL2 keeps one active camera for uMVPMatrix. This scene uses its own
    # explicit model-to-pixel projection in GLSL instead.
    el(gl, "Camera", name="cam", fov="60", nearClip="0.1", farClip="100",
       eye="0,0,3", center="0,0,0", up="0,1,0")
    el(gl, "Shader", name="toonPaint", vertex="shaders/paint.vert", fragment="shaders/paint.frag")
    el(gl, "Shader", name="eyePaint", vertex="shaders/eye.vert", fragment="shaders/eye.frag")

    toon = el(gl, "RenderMaterial", name="toon", shader="toonPaint", enableBlend="false",
              enableDepthTest="true", enableDepthWrite="true", cull="none", depthFunc="lequal")
    live_uniforms(toon)

    for side, x in (("eyeR", 0.8842105), ("eyeL", -0.8842105)):
        mat = el(gl, "RenderMaterial", name=side, shader="eyePaint", enableBlend="false",
                 enableDepthTest="true", enableDepthWrite="true", cull="none", depthFunc="lequal")
        live_uniforms(mat)
        uniform(mat, "uJoy", "float", "#active")
        el(mat, "Uniform", name="uOffset", type="float3", value=f"{x},-0.5368421,0.9684210")

    for index in TOON:
        el(gl, "Primitive", name=f"part{index:02d}", glb=f"mesh-{index:02d}.glb")
    for index in EYES:
        el(gl, "Primitive", name=f"part{index:02d}", glb=f"mesh-{index:02d}.glb")

    rp = el(gl, "RenderPass", name="mainPass")
    for index in TOON:
        el(rp, "Painter", material="toon", primitive=f"part{index:02d}")
    # Mesh14 is the +X side, mesh15 the -X side in the official asset.
    el(rp, "Painter", material="eyeR", primitive="part14")
    el(rp, "Painter", material="eyeL", primitive="part15")
    return root


def compact_glsl(path):
    """Source files stay annotated; MGL2's loader gets compact ASCII.

    The native shader loader is unhappy with long/complex sources after ARM
    translation. Keeping each packaged program below ~1 KB has been stable.
    """
    raw = path.read_text(encoding="utf-8").replace("\r\n", "\n").splitlines()
    lines = [line.split("//", 1)[0].strip() for line in raw]
    lines = [line for line in lines if line]
    assert lines[0] == "#version 300 es"
    body = "\n".join(lines[1:])
    body = re.sub(r"\s*([=+\-*/<>,;(){}\[\]])\s*", r"\1", body)
    body = re.sub(r"\s+", " ", body).strip()
    return (lines[0] + "\n" + body + "\n").encode("ascii")


def build(out=None):
    root = manifest()
    ET.indent(root)
    xml = ET.tostring(root, encoding="utf-8", xml_declaration=True)
    (HERE / "manifest-probe.xml").write_bytes(xml)
    out = out or HERE / "Orynnx-Live-Probe.mrc"
    with ZipFile(out, "w", ZIP_DEFLATED, compresslevel=6) as z:
        z.writestr("manifest.xml", xml)
        for shader in ("paint.vert", "paint.frag", "eye.vert", "eye.frag"):
            program = compact_glsl(HERE / "shaders" / shader)
            assert len(program) < 1024, (shader, len(program))
            z.writestr(f"shaders/{shader}", program)
        for index in TOON + EYES:
            z.write(HERE / "parts" / f"mesh-{index:02d}.glb", f"mesh-{index:02d}.glb")
    print(out, out.stat().st_size, "bytes")
    return out


if __name__ == "__main__":
    build()
