import subprocess,numpy as np,re,sys
# Offline worst-case mix check for CombatAudioEngine gains (see SoundEngine.masterGain).
# Usage (repo root, after :app:testDebugUnitTest wrote the weapon matrix):
#   python3 tools/audio/mix_headroom_sim.py [masterGain] [damageCueGain]
SR=48000
R="app/src/main/res/raw/"
cache={}
def load(k):
    if k not in cache:
        raw=subprocess.run(['ffmpeg','-v','error','-i',R+k+'.ogg','-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True,check=True).stdout
        cache[k]=np.frombuffer(raw,dtype=np.float32)
    return cache[k]
src=open("app/src/main/java/com/realwar/app/audio/WeaponAudio.kt").read()
vols={m[0]:float(m[1]) for m in re.findall(r'(?:pistol|rifle)\("(\w+)", ([0-9.]+)f',src)}
vols.update({m[0]:float(m[1]) for m in re.findall(r'weaponId = "(\w+)", fire = fire\("\w+"\), tail = "\w+", fireVolume = ([0-9.]+)f',src)})
cyc={m[0]:int(m[1]) for m in re.findall(r"\(`(\w+)`\) \| \w+ \| [\w+]+ \| \d+ \| (\d+) \|",open("app/build/reports/combat/weapon_matrix.md").read())}
MASTER=float(sys.argv[1]) if len(sys.argv)>1 else 0.78
DMG=float(sys.argv[2]) if len(sys.argv)>2 else 0.55
def sim(wid,dur=3.0,impact="imp_armor_1",hit=True):
    n=int(SR*(dur+2)); mix=np.zeros(n,np.float32)
    voices=[]  # start times of FIRE voices (stealing at 4)
    t=0.0; i=0
    while t<dur:
        # voice queue: drop >2.5s, cap 4 (steal oldest -> stop it)
        voices=[v for v in voices if t-v[0]<=2.5]
        while len(voices)>=4:
            st,k,g=voices.pop(0)
            s0=int(st*SR); x=load(k); e=min(len(x), int(t*SR)-s0)
            mix[s0+e:s0+len(x)] -= g*x[e:]   # stopped voice: remove remainder
        comp=1/np.sqrt(1+len(voices)*0.6); duck=0.9 if i>1 else 1
        k="wf_%s_%d"%(wid,1+i%3); g=min(1,vols[wid]*1.08*comp*duck*MASTER)
        s0=int(t*SR); x=load(k); mix[s0:s0+len(x)]+=g*x; voices.append((t,k,g))
        x=load(impact.replace("_1","_%d"%(1+i%3))); mix[s0:s0+len(x)]+=min(1,0.6*1.08*1.2*1.15*MASTER)*x
        if hit: x=load("fb_hit_tick"); mix[s0:s0+len(x)]+=0.42*MASTER*x
        if i%8==4: x=load("fb_damage"); mix[s0:s0+len(x)]+=DMG*MASTER*x
        if i%2==1: x=load("shell_brass_%d"%(1+i%3)); s1=s0+int(0.24*SR); mix[s1:s1+len(x)]+=0.22*MASTER*x
        t+=max(cyc[wid],80)/1000; i+=1
    pk=np.abs(mix).max(); over=np.mean(np.abs(mix)>1.0)*100
    return 20*np.log10(pk), over
rows=[(wid,cyc[wid])+sim(wid) for wid in vols]
print("master",MASTER)
for r in sorted(rows,key=lambda r:-r[2]): print("%-9s cycle %4d ms  peak %+6.2f dBFS  samples>0dBFS %.3f%%"%r)
