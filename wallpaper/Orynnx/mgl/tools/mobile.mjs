// Run with @gltf-transform/core and meshoptimizer installed, from mgl/.
import {createRequire} from 'node:module';
import {mkdirSync} from 'node:fs';
import {resolve} from 'node:path';
const req=createRequire(resolve(process.argv[2] || '.', 'package.json'));
const {NodeIO,Document,VertexLayout}=req('@gltf-transform/core');
const {MeshoptSimplifier:opt}=req('meshoptimizer');
await opt.ready;
const io=new NodeIO().setVertexLayout(VertexLayout.SEPARATE);
mkdirSync('parts/mobile',{recursive:true});
let total=0,out=0;
const file=i=>'mesh-'+String(i).padStart(2,'0')+'.glb';
for(const group of [[0,3,4,5],[1],[2],[6],[7],[8],[9,10,11,13,18],[12]]){
  const pos=[],rgb=[],indices=[];
  for(const i of group){
    const doc=await io.read('parts/'+file(i));
    const prim=doc.getRoot().listMeshes()[0].listPrimitives()[0];
    const xyz=prim.getAttribute('POSITION').getArray();
    const color=prim.getAttribute('COLOR_0')?.getArray();
    const idx=new Uint32Array(prim.getIndices().getArray());
    total+=idx.length/3;
    // Preserve colour boundaries on the coat. Leave morph/UV meshes untouched.
    const target=Math.floor(idx.length*.36/3)*3;
    const [tri]=color ? opt.simplifyWithAttributes(idx,xyz,3,color,4,[.18,.18,.18,0],null,target,.009,['ErrorAbsolute'])
                     : opt.simplify(idx,xyz,3,target,.008,['ErrorAbsolute']);
    const remap=new Map();
    for(const j of tri){
      if(!remap.has(j)){
        remap.set(j,pos.length/3);
        pos.push(...xyz.subarray(3*j,3*j+3));
        if(color)rgb.push(...color.subarray(4*j,4*j+4));
      }
      indices.push(remap.get(j));
    }
  }
  const dst=new Document(),buf=dst.createBuffer();
  const attr=(type,arr)=>dst.createAccessor().setBuffer(buf).setType(type).setArray(arr);
  const pr=dst.createPrimitive().setAttribute('POSITION',attr('VEC3',Float32Array.from(pos)));
  if(rgb.length)pr.setAttribute('COLOR_0',attr('VEC4',Float32Array.from(rgb)));
  if(pos.length/3>=65535)throw Error('16-bit index overflow');
  pr.setIndices(attr('SCALAR',Uint16Array.from(indices)));
  dst.createScene().addChild(dst.createNode().setMesh(dst.createMesh().addPrimitive(pr)));
  await io.write('parts/mobile/'+file(group[0]),dst);
  out+=indices.length/3;
}
console.log({total,out});
