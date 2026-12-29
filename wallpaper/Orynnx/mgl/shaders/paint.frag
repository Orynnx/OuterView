#version 300 es
precision highp float;
uniform vec4 uPull;
uniform vec4 uRoll;
in vec4 vColor;
in vec3 vSkin;
out vec4 fragColor;
vec3 toSrgb(vec3 c){
 c=clamp(c,0.,1.);
 return mix(c*12.92,1.055*pow(c,vec3(1./2.4))-.055,step(vec3(.0031308),c));
}
void main(){
 float side=uPull.z,wave=uPull.w;
 vec3 c=max(vColor.rgb,vec3(0.));
 vec3 d0=vSkin-vec3(sign(vSkin.x)*.79,-.77,1.18);
 float b0=exp(-.5*(d0.x*d0.x/.1296+d0.y*d0.y/.0324+d0.z*d0.z/.49));
 vec3 d1=vSkin-vec3(sign(vSkin.x)*1.44,-.79,1.02);
 float b1=exp(-.5*(d1.x*d1.x/.2704+d1.y*d1.y/.1024+d1.z*d1.z/.3025));
 float pinch=min(length(uPull.xy)*3.5,1.);
 float armed=step(0.,vSkin.x*side);
 float rosy=clamp((.72*b0+.48*b1*pinch*armed)*uRoll.w,0.,.95);
 c*=mix(vec3(1.),vec3(1.,.64,.68),rosy);
 c+=vec3(.026,.022,.012)*max(wave,0.);
 fragColor=vec4(toSrgb(c),1.);
}
