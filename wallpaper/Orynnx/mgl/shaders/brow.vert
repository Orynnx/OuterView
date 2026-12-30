#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
layout(location=3) in vec2 uv;
layout(location=5) in vec4 aColor;
uniform vec4 A;
out vec4 vColor;
out vec3 vSkin;
float shape(float v){
 return dot(mod(floor(v*vec4(16777216.,262144.,4096.,64.)),64.)-32.,A*vec4(.117,.22,.094,.044)/31.);
}
void main(){
 vec3 p=aPos+vec3(0.,shape(uv.x),shape(uv.y));
 vColor=aColor;
 vSkin=p;
 PROJECT
}
