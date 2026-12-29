#version 300 es
precision highp float;
out vec4 fragColor;
void main(){
 // Official Contour linear [0.0091, 0.0152, 0.0529] encoded to sRGB.
 fragColor=vec4(.1176,.1294,.2541,1.);
}
