#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
layout(location=3) in vec2 uv;
layout(location=5) in vec4 c;
uniform vec4 A;uniform vec4 B;
out vec4 vColor;
out vec3 vSkin;
vec3 bytes(float v){
 return mod(floor(v*vec3(16777216.,65536.,256.)),256.);
}
float shape(float v){
 return dot(mod(floor(v*vec4(16777216.,262144.,4096.,64.)),64.)-32.,A*vec4(.55,.255,.35,.115)/31.);
}
float mood(float v){
 return dot(bytes(v)-128.,B.xyz*vec3(.071,.226,.185)/127.);
}
void main(){
 vec3 p=aPos+vec3(shape(c.x),shape(c.y)+mood(uv.x),shape(c.z)+mood(uv.y));
 vColor=vec4(bytes(c.w)/255.,1.);
 vSkin=p;
 PROJECT
}
