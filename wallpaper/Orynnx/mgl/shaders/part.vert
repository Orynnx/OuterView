#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
layout(location=5) in vec4 aColor;
uniform vec4 uMotion;
uniform vec4 uPull;
uniform vec4 uRot;
uniform vec4 uRoll;
uniform vec4 uPart;
out vec4 vColor;
out vec3 vSkin;
void main(){
 vec3 p=aPos;
 // x=earFold, y=fringeSway, z=earSide(-1 L/+1 R), w=isFringe(0/1)
 float eb=smoothstep(.15,2.9,p.y);
 if(uPart.w>.5){
  float fw=smoothstep(2.1,-.1,p.y);
  p.x+=uPart.y*fw*.32;
  p.y+=abs(uPart.y)*fw*.06;
 }else{
  float a=uPart.x*eb;
  float ca=cos(a),sa=sin(a);
  vec2 d=p.xy-vec2(uPart.z*1.05,.15);
  p.xy=vec2(uPart.z*1.05,.15)+vec2(ca*d.x-sa*d.y,sa*d.x+ca*d.y);
  p.z-=abs(uPart.x)*eb*.18;
 }
 vec3 q=p-vec3(0.,.55,.25);
 float cr=uRoll.x,sr=uRoll.y;
 q=vec3(cr*q.x-sr*q.y,sr*q.x+cr*q.y,q.z);
 float cx=uRot.z,sx=uRot.w;
 q=vec3(q.x,cx*q.y-sx*q.z,sx*q.y+cx*q.z);
 float cy=uRot.x,sy=uRot.y;
 q=vec3(cy*q.x+sy*q.z,q.y,-sy*q.x+cy*q.z);
 vec3 r=q+vec3(uMotion.z,.55+uMotion.w,.25);
 vec2 xy=vec2(669.,392.)+74.*vec2(r.x,-(r.y-.6));
 gl_Position=vec4(xy.x/452.-1.,1.-xy.y/286.,-r.z*.03,1.);
 vColor=aColor;
 vSkin=aPos;
}
