/* Tokens: balances live in Firestore. A token is taken only when a sale succeeds. */
(()=>{
const C=window.BN_TOKENS||{};if(!(C.apiKey&&C.projectId&&C.payNumber&&C.adminEmail))return;
const DOC='projects/'+C.projectId+'/databases/(default)/documents',FS='https://firestore.googleapis.com/v1/'+DOC;
let ses=L('tk_ses',null),bal=L('tk_bal',0),rate=L('tk_rate',{def:1,map:{},packs:{}}),busy=false,held=false;
const admin=()=>!!ses&&ses.email===C.adminEmail.toLowerCase();
const phone=()=>ses?ses.email.split('@')[0]:'';
async function call(url,body,auth,method){
  const h={'Content-Type':'application/json'};if(auth)h.Authorization='Bearer '+await token();
  const r=await fetch(url,{method:method||(body?'POST':'GET'),headers:h,body:body&&JSON.stringify(body)});
  const j=await r.json().catch(()=>({}));
  if(!r.ok){const e=new Error((j.error&&j.error.message)||r.status);e.code=(j.error&&j.error.status)||'';e.http=r.status;throw e}
  return j;
}
function keep(j,email){ses={email,tok:j.idToken||j.id_token,ref:j.refreshToken||j.refresh_token,exp:Date.now()+3500e3};W('tk_ses',ses)}
async function token(){
  if(Date.now()>ses.exp)keep(await call('https://securetoken.googleapis.com/v1/token?key='+C.apiKey,{grant_type:'refresh_token',refresh_token:ses.ref}),ses.email);
  return ses.tok;
}
const S=v=>({stringValue:String(v)}),N=v=>({integerValue:String(v)});
/* one atomic write: record the id (only once ever) and move the wallet balance */
const move=(coll,id,num,delta)=>call(FS+':commit',{writes:[
  {update:{name:DOC+'/'+coll+'/'+id,fields:{phone:S(num),tokens:N(Math.abs(delta)),t:N(Date.now())}},currentDocument:{exists:false}},
  {transform:{document:DOC+'/wallets/'+num,fieldTransforms:[{fieldPath:'bal',increment:N(delta)}]},currentDocument:{exists:true}}]},true);

const cost=s=>{const n=rate.map[s.amount];return n!=null?n:rate.def};
const due=()=>L('tk_due',[]);
const free=s=>bal-due().reduce((a,d)=>a+d.n,0)-sales.filter(x=>x!==s&&x.tk&&!x.tkd&&(x.status==='dialing'||x.status==='pending')).reduce((a,x)=>a+x.tk,0);
window.tkHold=s=>{
  if(admin())return false;
  if(ses&&(s.tkd||free(s)>=cost(s))){if(!s.tkd)s.tk=cost(s);held=false;return false}
  if(!held){held=true;addLog(ses?'Not enough tokens. Sales are waiting until you buy more':'Sign in to Tokens before Bn can sell');paint()}
  return true;
};
/* admin phone: only exact token-package amounts buy tokens. Everything else is a normal bundle sale. */
const isOffer=a=>offers.some(o=>+o.amount===a);
const packs=()=>rate.packs||{};
window.tkPay=body=>{
  if(!admin())return false;
  const m=parsePay(body);if(!m)return false;
  const code=m[1],num=normPhone(m[5]),amt=parseFloat(String(m[4]).replace(/,/g,'')),q=L('tk_in',[]);
  /* a bundle price (or an ambassador payment) always wins, so selling never stops */
  if(!packs()[amt]||isOffer(amt)||BX('ambFor',num,amt))return false;
  if(!seen.includes(code)){seen.push(code);W('bs_seen',seen.slice(-400))}
  if(L('tk_done',[]).includes(code)||q.some(x=>x.code===code))return true;
  if(!num){addLog('Token payment '+code+' KSh '+amt+': number is hidden, add the tokens by hand');W('tk_done',L('tk_done',[]).concat(code).slice(-500));return true}
  q.push({code,num,amt});W('tk_in',q);sync();return true;
};
async function sync(){
  if(!ses||busy)return;busy=true;
  try{
    try{const d=await call(FS+'/config/tokens',null,true);rate=JSON.parse(d.fields.json.stringValue);W('tk_rate',rate)}catch(e){if(e.http!==404)throw e}
    if(admin()){
      for(const p of L('tk_in',[])){
        const n=packs()[p.amt];
        if(!n){addLog('Token payment '+p.code+' KSh '+p.amt+' matches no package now. Add the tokens by hand');}
        try{if(n){await move('topups',p.code,p.num,n);addLog('Added '+n+' tokens to '+p.num)}}
        catch(e){
          if(e.http===404){addLog('Token payment '+p.code+': '+p.num+' has no account yet. Will retry');continue}
          if(e.code!=='ALREADY_EXISTS')throw e;
        }
        W('tk_done',L('tk_done',[]).concat(p.code).slice(-500));W('tk_in',L('tk_in',[]).filter(x=>x.code!==p.code));
      }
    }else{
      sales.filter(s=>s.tk&&!s.tkd&&s.status==='success').forEach(s=>{
        s.tkd=1;W('tk_due',due().concat({id:phone()+'_'+String(s.id).replace(/\W/g,''),n:s.tk}));save();
      });
      for(const d of due()){
        try{await move('charges',d.id,phone(),-d.n)}catch(e){if(e.code!=='ALREADY_EXISTS')throw e}
        W('tk_due',due().filter(x=>x.id!==d.id));
      }
      const w=await call(FS+'/wallets/'+phone(),null,true);bal=+w.fields.bal.integerValue;W('tk_bal',bal);
    }
  }catch(e){console.log('tokens: '+e.message)}
  busy=false;paint();
}

/* ---------- button and box ---------- */
const chip=document.createElement('button'),box=document.createElement('dialog');
chip.style.cssText='position:fixed;left:10px;bottom:84px;z-index:40;border:0;border-radius:20px;padding:9px 14px;font-weight:700;background:#ffc700;color:#222;box-shadow:0 2px 8px #0005';
box.style.cssText='width:min(92vw,360px);border:0;border-radius:16px;padding:18px';
document.body.append(chip,box);
const paint=()=>{chip.textContent='\u{1FA99} '+(!ses?'Sign in':admin()?'Admin':bal-due().reduce((a,d)=>a+d.n,0))};
const inp=(id,ph,type)=>'<input id="'+id+'" placeholder="'+ph+'" type="'+(type||'text')+'" style="width:100%;margin:5px 0;padding:10px">';
const btn=(id,t)=>'<button id="'+id+'" class="btn p" style="margin:6px 6px 0 0">'+t+'</button>';
const $$=id=>box.querySelector('#'+id),say=t=>{$$('tkm').textContent=t};
function open(){
  let h='<h3>Tokens</h3>';
  if(!ses)h+=inp('tku','Your M-Pesa number (admin: email)')+inp('tkp','Password (6+ characters)','password')+btn('tkin','Sign in')+btn('tknew','Create account');
  else if(admin())h+='<p>Token packages, KSh=tokens (use amounts no offer has), for example 105=100, 510=520</p>'+inp('tkpk','')+'<p>Tokens for offers not listed</p>'+inp('tkdf','','number')+'<p>Offer price=tokens, for example 20=1, 50=2</p>'+inp('tkmp','')+btn('tksave','Save prices')+'<p>Add tokens by hand</p>'+inp('tkn','Number 07...')+inp('tkq','Tokens','number')+btn('tkadd','Add')+btn('tkout','Sign out');
  else h+='<p>Balance: <b>'+bal+'</b> tokens</p><p>To buy: M-Pesa &gt; Lipa na M-Pesa &gt; Buy Goods and Services &gt; Till <b>'+esc(C.payNumber)+'</b>. Pay from <b>'+phone()+'</b>. Send exactly one of these amounts:</p><p>'+(Object.entries(packs()).map(a=>'<b>KSh '+a[0]+'</b> = '+a[1]+' tokens').join('<br>')||'No packages set yet')+'</p><p>Tokens show up by themselves.</p>'+btn('tkout','Sign out');
  box.innerHTML=h+'<p id="tkm"></p>'+btn('tkx','Close');
  const on=(id,f)=>{const e=$$(id);if(e)e.onclick=async()=>{try{await f()}catch(x){say(x.message)}}};
  const sign=async op=>{
    const u=$$('tku').value.trim().toLowerCase(),password=$$('tkp').value,num=u.includes('@')?null:normPhone(u);
    if(!num&&!u.includes('@'))return say('Enter a valid number');
    const email=num?num+'@bn.tokens':u;
    keep(await call('https://identitytoolkit.googleapis.com/v1/accounts:'+op+'?key='+C.apiKey,{email,password,returnSecureToken:true}),email);
    if(num){try{await call(FS+'/wallets?documentId='+num,{fields:{bal:N(0)}},true)}catch(e){if(e.code!=='ALREADY_EXISTS')throw e}}
    await sync();open();
  };
  on('tkin',()=>sign('signInWithPassword'));on('tknew',()=>sign('signUp'));
  on('tkout',()=>{ses=null;bal=0;W('tk_ses',null);W('tk_bal',0);paint();open()});
  on('tkx',()=>box.close());
  if(admin()){
    $$('tkpk').value=Object.entries(packs()).map(a=>a.join('=')).join(', ');$$('tkdf').value=rate.def;$$('tkmp').value=Object.entries(rate.map).map(a=>a.join('=')).join(', ');
    on('tksave',async()=>{
      const list=id=>{const o={};$$(id).value.split(',').forEach(p=>{const[a,n]=p.split('=').map(Number);if(a>0&&n>=0)o[a]=Math.round(n)});return o};
      const pk=list('tkpk'),clash=Object.keys(pk).filter(a=>isOffer(+a));
      if(clash.length)return say('KSh '+clash.join(', ')+' is already an offer price. Choose another amount');
      const r={def:Math.max(0,Math.round(+$$('tkdf').value)),map:list('tkmp'),packs:pk};
      await call(FS+'/config/tokens',{fields:{json:S(JSON.stringify(r))}},true,'PATCH');rate=r;W('tk_rate',r);say('Saved');
    });
    on('tkadd',async()=>{const num=normPhone($$('tkn').value),n=Math.round(+$$('tkq').value);if(!num||!n)return say('Enter number and tokens');await move('topups','hand'+Date.now(),num,n);say('Added')});
  }
  if(!box.open)box.showModal();
}
chip.onclick=open;paint();sync();setInterval(sync,10000);
})();
