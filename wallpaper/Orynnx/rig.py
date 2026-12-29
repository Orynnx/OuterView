"""Additional poses for the original Orynnx16 Blender rig, in screen order.

For the pinched cheek use the existing muzzle cage. Apply loads in head
coordinates before rendering, so ink, fur and the lightning mark move together.
The original blend is never saved.
"""
from math import radians, pi
from pathlib import Path
import bpy
import numpy as np

objects = bpy.data.objects
face, head = objects['Face Controls'], objects['Head']
ears = {s:objects['Ear pivot.'+s] for s in 'LR'}
rotations = {s:o.rotation_euler.copy() for s,o in ears.items()}
cage = objects['Muzzle • Elastic volume']
neutral = dict(face.items())
neutral.update(GazeX=0.,GazeZ=0.)
camera=bpy.context.scene.camera
camera.rotation_euler=(pi/2,0.,0.)
camera.location=(0.,-18.,.62)
camera.data.shift_x=0.
c = np.array(cage.location)
scale = np.array(cage.scale)
base = cage.data.shape_keys.key_blocks[0]
control = np.empty((len(base.data),3),'f')
base.data.foreach_get('co',control.ravel())
grid = control*scale+c
handles = [cage.shape_key_add(name='Cheek grip '+s,from_mix=False) for s in 'RL']


def grip(mirror):
    side = 'L' if mirror == 1 else 'R'
    paw = objects['Paw • cheek.'+side]
    radius = paw['Contact radius']
    x,y,z = grid.T
    # A broad grip from below the socket, tapering to zero near the nose.
    u, v, w = mirror*x-1.68, y+.85, z+1.225
    footprint = np.exp(-.5*((u/(radius*3.9))**2+(v/1.22)**2+(w/.54)**2))
    def ease(t):
        t = np.clip(t,0.,1.)
        return t*t*(3-2*t)
    footprint *= ease((mirror*x-.20)/1.07)*ease((-.68-z)/.4)*ease((z+2.2)/.52)
    # As the cheek stretches its cross section becomes thinner.
    delta = np.stack((mirror*(.46+.038*u),-.067-.112*v,.08-.21*w),1)
    return footprint[:,None]*delta


for sign,key in zip((-1,1),handles):
    coords = control+grip(sign)/scale
    key.data.foreach_set('co',np.ascontiguousarray(coords,'f').ravel())
    key.slider_min = -1.


def set_pose(idx):
    for k,v in neutral.items():face[k]=v
    for side,ear in ears.items():
        ear.rotation_euler=rotations[side]
        ear['Fold']=ear['Flick']=0.
    for key in handles:key.value=0.
    if idx == 7: # momentary response to a real charging event
        face['Grin']=.64
        face['Joy_L']=face['Joy_R']=1.
        face['Blush']=.88
        for o in ears.values():o['Flick']=.57
    elif 8 <= idx <= 13:
        which,level = divmod(idx-8,3)
        side = 'RL'[which]
        sign = (-1,1)[which]
        amount = (.32,.68,1.)[level]
        ear = ears[side]
        ear['Fold']=.38*amount
        ear['Flick']=.82*amount
        ear.rotation_euler.y += radians(15*amount*sign)
        ear.rotation_euler.x += radians(8*amount)
        face['Blink_'+side]=amount
        face['GazeX']=sign*.67*amount
        face['GazeZ']=.49*amount
        face['Blush']=.34+.33*amount
    else:
        which,level = divmod(idx-14,8)
        side = 'RL'[which]
        sign = (-1,1)[which]
        amount = (-.76,-.48,-.24,.20,.40,.60,.80,1.)[level]
        strength=abs(amount)
        handles[which].value=amount
        face['Press']=.37*strength
        face['Pout']=.91*strength
        face['Blink_'+side]=min(1.,strength*1.36)
        face['Worry']=.46*strength
        face['Blush']=.34+.48*strength
        face['GazeX']=sign*.80*strength
        ears[side].rotation_euler.y += radians(2*strength*sign)
    cage.data.update_tag()
    face.update_tag()
    for ear in ears.values():ear.update_tag()
    bpy.context.view_layer.update()


def render(indices, output):
    scene=bpy.context.scene
    scene.render.resolution_percentage=56
    scene.cycles.samples=5
    scene.render.film_transparent=True
    scene.render.image_settings.file_format='PNG'
    scene.render.image_settings.color_mode='RGBA'
    scene.render.use_persistent_data=True
    for idx in indices:
        assert 7<=idx<=29
        set_pose(idx)
        scene.render.filepath=str(output/f'fox_{idx}.png')
        bpy.ops.render.render(write_still=True)


if __name__=='__main__':
    import sys
    indices = list(map(int,sys.argv[sys.argv.index('--')+1:])) if '--' in sys.argv else range(7,30)
    render(indices,Path(__file__).resolve().parent/'art')
