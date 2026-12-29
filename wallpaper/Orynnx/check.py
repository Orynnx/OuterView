import bpy
s=bpy.context.scene
print(s.camera,s.render.engine,s.render.resolution_x,s.render.resolution_y,s.frame_end)
for o in s.objects:
 print(o.name,o.type,o.hide_render,*( [k.name for k in o.data.shape_keys.key_blocks][:45] if getattr(o.data,'shape_keys',None) else []))
print('missing',[i.filepath for i in bpy.data.images if not i.packed_file][:12])
