#version 300 es
precision highp float;
in vec4 vColor;
in vec3 vSkin;
out vec4 fragColor;
void main(){
 vec3 c=vColor.rgb;
 float d=vSkin.y+.687+.0385948*vSkin.x*vSkin.x;
 float aa=max(fwidth(d)*.5,.0001);
 if(c.r>.5)c=mix(c,vec3(.278894,.346704,.527115),smoothstep(-aa,aa,d));
 fragColor=vec4(mix(c*12.92,1.055*pow(c,vec3(1./2.4))-.055,step(vec3(.0031308),c)),1.);
}
