// Convert the official meshopt/quantized Orynnx16 avatar into the subset MGL2
// GLBParser accepts: float attributes, single buffer, no skin streams.
// Each output file holds exactly one glTF mesh with one primitive.
import { Document, NodeIO, VertexLayout } from '@gltf-transform/core';
import { ALL_EXTENSIONS } from '@gltf-transform/extensions';
import { dequantize } from '@gltf-transform/functions';
import { mkdirSync } from 'node:fs';

const [src, outDir, reportFile] = process.argv.slice(2);
mkdirSync(outDir, { recursive: true });
// MGL2's GLB loader reads tightly packed attributes from separate views;
// glTF Transform's default interleaved output gives it garbage COLOR_0.
const io = new NodeIO().registerExtensions(ALL_EXTENSIONS).setVertexLayout(VertexLayout.SEPARATE);
const srcDoc = await io.read(src);
await srcDoc.transform(dequantize({ pattern: /^(?!JOINTS_).*$/ }));
const report = [];
for (const [meshIndex, mesh] of srcDoc.getRoot().listMeshes().entries()) {
  const prim = mesh.listPrimitives()[0];
  const out = new Document();
  const buffer = out.createBuffer();
  const pos = out.createAccessor().setType('VEC3').setArray(prim.getAttribute('POSITION').getArray().slice()).setBuffer(buffer);
  const np = out.createPrimitive().setAttribute('POSITION', pos);
  const info = { meshIndex, positionCount: pos.getCount(), attributes: ['POSITION'] };
  const color = prim.getAttribute('COLOR_0');
  if (color) {
    const attr = out.createAccessor().setType(color.getType()).setArray(color.getArray().slice()).setBuffer(buffer);
    np.setAttribute('COLOR_0', attr);
    info.attributes.push('COLOR_0');
    info.colorType = color.getType();
  }
  const uv = prim.getAttribute('TEXCOORD_0');
  if (uv) {
    const attr = out.createAccessor().setType('VEC2').setArray(uv.getArray().slice()).setBuffer(buffer);
    np.setAttribute('TEXCOORD_0', attr);
    info.attributes.push('TEXCOORD_0');
  }
  const indices = prim.getIndices();
  if (indices) {
    const arr = indices.getArray();
    const comp = arr instanceof Uint16Array ? 5123 : arr instanceof Uint32Array ? 5125 : 5121;
    const idx = out.createAccessor().setType('SCALAR').setArray(arr.slice()).setBuffer(buffer);
    // NodeIO chooses the narrowest index type while writing.
    np.setIndices(idx);
    info.indexCount = arr.length;
    info.indexSourceComponent = comp;
  }
  const om = out.createMesh().addPrimitive(np);
  const node = out.createNode().setMesh(om);
  out.createScene().addChild(node);
  const file = `${outDir}/mesh-${String(meshIndex).padStart(2, '0')}.glb`;
  await io.write(file, out);
  info.file = file.split('/').pop();
  report.push(info);
}
const { writeFileSync } = await import('node:fs');
writeFileSync(reportFile, JSON.stringify(report, null, 1));
console.log(report.map((r) => `${r.meshIndex}: ${r.positionCount} vertices, ${r.indexCount / 3} tris, ${r.attributes.join('+')}`).join('\n'));
