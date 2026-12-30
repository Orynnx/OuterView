#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
layout(location=5) in vec4 aColor;
uniform vec4 X;uniform vec4 Y;uniform vec4 Z;
uniform vec4 uPull;

uniform vec4 uRoll;
uniform vec4 uPart;

out vec4 vColor;
out vec3 vSkin;
void main(){
 vec3 p=aPos;
 // x=flex, y=ear side or zero for bangs, z=tip, w=nod
 float eb=smoothstep(.15,2.9,p.y);
 if(uPart.y==0.){
  float fw=(1.-smoothstep(-.1,2.1,p.y));
  p.x+=clamp(uPart.x*.7+uPart.z*.55*fw,-.48,.48)*fw;
  p.z+=uPart.w*.4*fw;
  p.y+=abs(uPart.x)*fw*.06;
 }else{
  float a=clamp(uPart.x+uPart.z*.45*eb,-.64,.64)*eb;
  float ca=cos(a),sa=sin(a);
  vec2 d=p.xy-vec2(uPart.y*1.05,.15);
  p.xy=vec2(uPart.y*1.05,.15)+vec2(ca*d.x-sa*d.y,sa*d.x+ca*d.y);
  p.z+=clamp(uPart.w,-.4,.4)*eb*(.49+.39*eb)-abs(a)*.18;
 }
 vec4 h=vec4(p,1.);
 vec3 r=vec3(dot(X,h),dot(Y,h),dot(Z,h));
 vec2 xy=vec2(669.,423.)+68.*vec2(r.x,-r.y);
 gl_Position=vec4(xy.x/452.-1.,1.-xy.y/286.,-r.z*.03,1.);
 vColor=aColor;
 vSkin=aPos;
}
