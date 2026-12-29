"""One continuous backplate for the character, camera gauges and time."""
from PIL import Image
import numpy as np
from layout import CANVAS, PAD_X, PAD_Y


def render(art):
    w,h = CANVAS
    y,x = np.mgrid[:h,:w].astype('float32')

    def edge(value):
        return (.5+.5*np.tanh(value))[...,None]

    def paint(a,b,weight):
        return a+(np.float32(b)-a)*weight

    def save(name,rgb):
        Image.fromarray(np.rint(np.clip(rgb,0,255)).astype('uint8')).save(art/name)

    # The light follows the line between the cameras, past the ears and
    # through all four numerals. Sample the same geometry in both states.
    u = (x-584)/302
    a = y-148+.315*(x-590)-48*np.sin(u*3.8+.05)
    ground = paint(np.float32([52,64,97]),[90,112,154],edge((x-524)/222)*.79)
    ground = paint(ground,[35,45,73],edge((a+65)/70))
    ground = paint(ground,[80,94,121],edge((a+5)/48)*.43)
    ground = paint(ground,[152,172,211],edge(a/2.75))
    ground = paint(ground,[60,80,119],edge((a-18)/26))
    ground = paint(ground,[71,89,128],edge((a-87)/39))
    ground = paint(ground,[133,150,185],edge((y-452)/117)*.65)
    ground += np.random.default_rng(87).normal(0,.97,(h,w,1)).astype('float32')
    save('sky.png',ground)

    # Leave the OLED black behind the centred clock and the sleeping portrait.
    shoulder = edge((280-x)/45)
    glow = edge(a/9)*edge((30-a)/30)
    night = shoulder*paint(np.float32([12,16,26]),[17,23,35],edge(a/82))
    night += glow*(.26+.74*shoulder)*np.float32([13,18,25])
    save('night.png',night)
    overscan(art)


def overscan(art):
    """Mirror only the outer PAD pixels so the parallax layer cannot expose an edge.

    The central 904 x 572 pixels are byte-identical to sky.png, which is also
    the backplate sampled by the glass renderer. When the backdrop and glass
    move together their prerecorded refraction still matches the visible sky.
    """
    sky=np.asarray(Image.open(art/'sky.png').convert('RGB'))
    wide=np.pad(sky,((PAD_Y,PAD_Y),(PAD_X,PAD_X),(0,0)),mode='reflect')
    Image.fromarray(wide).save(art/'sky_motion.png')
