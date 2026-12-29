"""Render all 30 poses from the user's original model without saving the blend."""
import bpy,math,pathlib,sys
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parent))
import rig
s=bpy.context.scene
s.render.resolution_percentage=56
s.cycles.samples=5
s.render.film_transparent=True
s.render.image_settings.file_format='PNG'
s.render.image_settings.color_mode='RGBA'
face=s.objects['Face Controls']
head=s.objects['Head']
base=head.rotation_euler.copy()
defaults=rig.neutral
folder=pathlib.Path(__file__).parent/'art'
folder.mkdir(exist_ok=True)
for i,(tilt,flick,pose) in enumerate([
 (0,0,dict(Blush=.34)),
 (0,0,dict(Blush=.34,Blink_L=1.,Blink_R=1.)),
 (0,.7,dict(Grin=.7,Joy_L=1.,Joy_R=1.,Blush=1.)),
 (0,.35,dict(Heart=1.,Blush=.94,Wide=.4)),
 (0,.6,dict(Star=1.,Oh=.85,Wide=.7,Blush=.46)),
 (0,.2,dict(Joy_R=1.,Bleh=.92,Blush=.72)),
 (0,.3,dict(Sleep=1.,Blush=.24))]):
 for k,v in defaults.items():face[k]=pose.get(k,v)
 face.update_tag()
 head.rotation_euler.y=base.y+math.radians(tilt)
 for side in 'LR':
  ear=s.objects['Ear pivot.'+side]
  ear['Flick']=flick
  ear.update_tag()
 bpy.context.view_layer.update()
 s.render.filepath=str(folder/f'fox_{i}.png')
 bpy.ops.render.render(write_still=True)
head.rotation_euler=base
rig.render(range(7,30),folder)
