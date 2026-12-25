const {chromium}=require('playwright');const {spawn}=require('child_process');const [,,mode,k,n]=process.argv,FPS=60,DUR=31
;(async()=>{const b=await chromium.launch({args:['--allow-file-access-from-files']});const p=await b.newPage({viewport:{width:1920,height:1080},deviceScaleFactor:mode=='sheet'?.25:1});p.on('pageerror',e=>console.log(''+e));await p.goto('file://'+__dirname+'/video.html');await p.evaluate(()=>window.ready)
if(mode=='sheet'){let i=0;for(const t of k.split(',')){await p.evaluate(t=>render(t),+t);await p.screenshot({path:`sh/${String(i++).padStart(2,'0')}.png`})}}
else{const N=FPS*DUR,a=Math.round(N*k/n),z=Math.round(N*(+k+1)/n);const f=spawn('ffmpeg',['-y','-loglevel','error','-f','image2pipe','-c:v','mjpeg','-r',''+FPS,'-i','-','-c:v','libx264','-threads','1','-preset','veryfast','-crf','14','-pix_fmt','yuv420p',`part${k}.mp4`],{stdio:['pipe','inherit','inherit']})
for(let i=a;i<z;i++){await p.evaluate(t=>render(t),i/FPS);const s=await p.screenshot({type:'jpeg',quality:95});if(!f.stdin.write(s))await new Promise(r=>f.stdin.once('drain',r))}f.stdin.end();await new Promise(r=>f.on('close',r))}
console.log('DONE');await b.close()})()
