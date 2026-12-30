"""Bake Orynnx16 expression deltas into float attributes accepted by MGL2.
Input is the blog GLB after gltf-transform copy (meshopt decode) and dequantize.
"""
from pathlib import Path
import json, struct, sys
import numpy as np

BASE = Path(__file__).resolve().parents[1] / "parts"

def read(path):
    data = path.read_bytes()
    size = struct.unpack_from("<I", data, 12)[0]
    return json.loads(data[20:20+size]), data[28+size:]

def array(doc, data, index):
    a = doc["accessors"][index]
    assert a["componentType"] == 5126
    v = doc["bufferViews"][a["bufferView"]]
    k = int(a["type"][-1])
    return np.ndarray((a["count"], k), "<f4", data,
                      offset=v.get("byteOffset", 0)+a.get("byteOffset", 0),
                      strides=(v.get("byteStride", 4*k), 4))

def pack(values, bits):
    # Signed fixed point with an exact zero, stored in [0,1) without losing bits.
    mid = 1 << (bits-1)
    q = np.rint(values * (mid-1)).astype(np.int64)
    assert abs(q).max() < mid
    return ((q+mid) @ (1 << (bits*np.arange(values.shape[-1])))) / 16777216

def bake(src):
    g,b = read(src)
    v = g["bufferViews"][g["images"][0]["bufferView"]]
    start = v.get("byteOffset",0)
    (BASE/"iris.png").write_bytes(b[start:start+v["byteLength"]])
    for i in (16,17,19,20):
        mesh = g["meshes"][i]
        p = mesh["primitives"][0]
        pos = array(g,b,p["attributes"]["POSITION"])
        color = array(g,b,p["attributes"]["COLOR_0"])
        targets = {k:array(g,b,t["POSITION"]) for k,t in zip(mesh["extras"]["targetNames"],p["targets"])}
        path = BASE/f"mesh-{i:02}.glb"
        h,old = read(path)
        prim = h["meshes"][0]["primitives"][0]
        assert np.allclose(pos,array(h,old,prim["attributes"]["POSITION"]))
        idx = h["accessors"][prim["indices"]]
        view = h["bufferViews"][idx["bufferView"]]
        offset = view.get("byteOffset",0)
        data = bytearray(old[offset:offset+view["byteLength"]])
        h["bufferViews"] = [dict(view,byteOffset=0)]
        h["accessors"] = [dict(idx,bufferView=0)]
        prim["indices"] = 0
        def add(name,values):
            data.extend(bytes(-len(data)%4))
            raw = np.asarray(values,dtype="<f4").tobytes()
            j = len(h["accessors"])
            h["bufferViews"].append(dict(buffer=0,byteOffset=len(data),byteLength=len(raw),target=34962))
            acc = dict(bufferView=j,componentType=5126,count=len(pos),type=f"VEC{values.shape[1]}")
            if name=="POSITION":
                acc.update(min=pos.min(0).tolist(),max=pos.max(0).tolist())
            h["accessors"].append(acc)
            prim["attributes"][name]=j
            data.extend(raw)
        add("POSITION",pos)
        if i<19:
            # Brow motion is entirely in the YZ plane.
            uv = pack(np.stack([targets[k][:,1:] / f for k,f in
                zip(("BrowUp","Angry","Worry","Joy"),(.117,.22,.094,.044))],axis=-1),6)
            col = color
        else:
            shape = pack(np.stack([targets[k] / f for k,f in
                zip(("Blink","Blink_arc","Joy","Joy_arc"),(.55,.255,.35,.115))],axis=-1),6)
            uv = pack(np.stack([targets[k][:,1:] / f for k,f in
                zip(("Wide","Angry","Worry"),(.071,.226,.185))],axis=-1),8)
            rgb = np.rint(color[:,:3]*255) @ np.array([1,256,65536])
            col = np.column_stack((shape,rgb/16777216))
        add("TEXCOORD_0",uv)
        add("COLOR_0",col)
        h["buffers"][0]["byteLength"]=len(data)
        js=json.dumps(h,separators=(",",":")).encode()
        js+=b" "*(-len(js)%4)
        path.write_bytes(struct.pack("<4s4I",b"glTF",2,28+len(js)+len(data),len(js),0x4e4f534a)+js+
                         struct.pack("<2I",len(data),0x004e4942)+data)

if __name__=="__main__":
    bake(Path(sys.argv[1]))
