#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
out vec2 vPos;
void main(){
 gl_Position=vec4(aPos.xy,0.999,1.);
 vPos=vec2((aPos.x+1.)*452.,(1.-aPos.y)*286.);
}
