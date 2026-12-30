#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
layout(location=3) in vec2 aUv;
uniform vec4 gaze;
out vec2 vUv;
void main(){
 vec3 p=aPos+vec3(gaze.x,-.5368421,.9684210);
 vUv=aUv+gaze.yz;
 PROJECT
}
