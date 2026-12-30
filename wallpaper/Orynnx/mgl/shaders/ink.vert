#version 300 es
precision highp float;
layout(location=0) in vec3 aPos;
uniform vec4 X;uniform vec4 Y;uniform vec4 Z;
uniform vec4 uPull;

uniform vec4 uRoll;
void main(){
 if(uRoll.z<.5){gl_Position=vec4(2.,2.,2.,1.);return;}
 vec3 p=aPos;
 float x=p.x*uPull.z;
 float e=smoothstep(1.16,1.73,x);
 float m=smoothstep(.33,1.34,x)*smoothstep(-.85,.45,p.z+e*.6)*(1.-smoothstep(-1.35+e*.51,-.83+e*1.05,p.y))*smoothstep(-1.98,-1.37,p.y);
 vec4 h=vec4(p,1.);
 vec3 r=vec3(dot(X,h),dot(Y,h),dot(Z,h));
 r.xy+=uPull.xy*vec2(1.,.32+.55*e)*m;
 r.z-=.18*length(uPull.xy)*smoothstep(.4,1.1,x);
 vec2 xy=vec2(669.,423.)+68.*vec2(r.x,-r.y);
 gl_Position=vec4(xy.x/452.-1.,1.-xy.y/286.,-r.z*.03,1.);
}
