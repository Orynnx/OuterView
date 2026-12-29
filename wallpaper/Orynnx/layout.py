"""Screen-space geometry shared by the builder and its desktop preview."""
CANVAS = (904, 572)
LENS_X, LENS_Y = 140, (142, 430)
APERTURE = 129
MID = (LENS_Y[0] + LENS_Y[1]) // 2
# Preview assumption only. Eight additional pixels around each reference disk.
GUARD_EXTRA = 8
RADIUS = 142
# Only the right shoulders have enough room for a gauge with a protector fitted.
ARC_SWEEP = 96
CHARGE_ANGLE = -48
WALK_ANGLE = -48
POWER_X = 219
FACE_X, FACE_Y, FACE_SIZE = 448, 173, 442
DREAM_X, DREAM_Y, DREAM_SIZE = 648, 182, 207
SHADOW_PAD = 24

# Depth parallax from the rear-display gravity vector. Offsets are screen
# pixels at the extreme (+/-1) of the normalized, upright-zeroed sensor axes.
# The art is overscanned by PAD_X/PAD_Y so the backdrop never exposes an edge.
PAD_X, PAD_Y = 8, 6
BACK_DX, BACK_DY = -5, -3
FACE_DX, FACE_DY = 6, 4

# The central pose owns the antialiased contour. Each side then adds just
# the lit interior, in order from zero tilt outwards.
LIGHT_STEPS = 3


def glass_states():
    yield 0, ''
    for side, sign in (('west',-1), ('east',1)):
        for step in range(1,LIGHT_STEPS+1):
            yield sign*step, f'{side}{step}_'
