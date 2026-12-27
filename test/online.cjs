// Optional integration check for the HTML bridge in desktop Chromium.
// No requests to the video host are intercepted. No Android or audio assertions.
const fs = require('node:fs');
const {chromium} = require('playwright');
const html = fs.readFileSync(__dirname+'/../app/src/main/assets/embed721.html','utf8');
const cases = [
  ['Жмурки','ee5e91ee90377d6029163fce6d3574ea',6319],
  ['Председатель S01E01','90ee7225dcc6c17a9b0fcb267447551b',5624],
  ['Достучаться до небес','2a32e9af4a8be0f8505d30fd3be52aeb',5336]
];
async function check(browser,[title,id,expected]){
  const page=await browser.newPage({viewport:{width:720,height:405}});
  const base='https://app.kadr.preview80/';
  const url='https://rutube.ru/play/embed/'+id+'?autoplay=true&autostartmute=false&skinColor=9ee9d5&getPlayOptions=title,duration,is_deleted,is_paid,is_hidden';
  const body=html.replace('__CONFIG__',JSON.stringify({kind:'rt',url,start:0}));
  try{
    await page.route(base,r=>r.fulfill({contentType:'text/html',body}));
    const start=Date.now();
    await page.goto(base,{waitUntil:'domcontentloaded'});
    let ready=false,first=0,limit=start+24000;
    while(Date.now()<limit){
      const s=await page.evaluate(()=>window.kadrReport());
      if(s.error)throw new Error('platform error');
      if(!ready&&s.ready){
        ready=true;
        limit=Date.now()+35000;
        console.log(title,'ready ms',Date.now()-start);
      }
      if(!s.ad&&s.moved&&s.state==='playing'&&s.t>0&&s.len>0){
        if(Math.abs(s.len-expected)>4)throw new Error('unexpected duration '+s.len);
        if(!first){first=s.t;limit=Date.now()+16000;}
        if(s.t-first>=5){
          console.log(title,'metadata',s.title,'playing',first.toFixed(2),'->',s.t.toFixed(2),'duration',s.len.toFixed(1));
          if(!process.argv.includes('--controls')||id!==cases[0][1])return;
          await page.evaluate(()=>window.kadrCommand('pause',0));
          await page.waitForTimeout(1700);
          const before=await page.evaluate(()=>window.kadrReport());
          await page.waitForTimeout(1800);
          const after=await page.evaluate(()=>window.kadrReport());
          console.log('pause',before.state,before.t,after.state,after.t);
          if(Math.abs(before.t-after.t)>0.25||after.state!=='paused')throw Error('Pause incorrect');
          await page.evaluate(()=>{window.kadrCommand('seek',25);window.kadrCommand('play',0)});
          for(let i=0;i<32;i++){
            await page.waitForTimeout(750);
            const resumed=await page.evaluate(()=>window.kadrReport());
            if(i%5===0)console.log('seek',resumed.state,resumed.t);
            if(resumed.t>26&&resumed.state==='playing'){console.log('Controls passed at',resumed.t);return;}
          }
          throw Error('seek or resume timeout');
        }
      }
      await page.waitForTimeout(430);
    }
    throw new Error('timed out waiting for playback');
  }catch(e){console.error(title,e.message.slice(0,125));process.exitCode=1;}
  finally{await page.close();}
}
(async()=>{
  const options={args:['--autoplay-policy=no-user-gesture-required','--disable-dev-shm-usage']};
  if(process.env.CHROMIUM)options.executablePath=process.env.CHROMIUM;
  if(process.env.HTTPS_PROXY)options.proxy={server:process.env.HTTPS_PROXY};
  const browser=await chromium.launch(options);
  try{await Promise.all(cases.map(c=>check(browser,c)));}finally{await browser.close();}
})().catch(err=>{console.error(err.message.slice(0,200));process.exitCode=1;});
