#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
uniform vec4 uMotion;
uniform vec4 uPull;
uniform vec4 uRot;
uniform vec4 uRoll;
void main(){
 if(uRoll.z<.5){gl_Position=vec4(2.,2.,2.,1.);return;}
 vec3 p=aPos;
 float x=p.x*uPull.z;
 float e=smoothstep(1.16,1.73,x);
 float m=smoothstep(.33,1.34,x)*smoothstep(-.85,.45,p.z+e*.6)*(1.-smoothstep(-1.35+e*.51,-.83+e*1.05,p.y))*smoothstep(-1.98,-1.37,p.y);
 vec3 q=p-vec3(0.,.55,.25);
 float cr=uRoll.x,sr=uRoll.y;
 q=vec3(cr*q.x-sr*q.y,sr*q.x+cr*q.y,q.z);
 float cx=uRot.z,sx=uRot.w;
 q=vec3(q.x,cx*q.y-sx*q.z,sx*q.y+cx*q.z);
 float cy=uRot.x,sy=uRot.y;
 q=vec3(cy*q.x+sy*q.z,q.y,-sy*q.x+cy*q.z);
 vec3 r=q+vec3(uMotion.z,.55+uMotion.w,.25);
 r.xy+=uPull.xy*vec2(1.,.32+.55*e)*m;
 r.z-=.18*length(uPull.xy)*smoothstep(.4,1.1,x);
 vec2 xy=vec2(669.,392.)+74.*vec2(r.x,-(r.y-.6));
 gl_Position=vec4(xy.x/452.-1.,1.-xy.y/286.,-r.z*.03,1.);
}
