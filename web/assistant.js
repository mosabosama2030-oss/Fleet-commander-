(() => {
"use strict";
const KEY="fc.groq.api-key.v1", MODEL="fc.groq.model.v1";
const nav=document.querySelector(".main-nav"), main=document.getElementById("main-content"), settings=document.querySelector('[data-page="settings"]');
if(!nav||!main||!settings)return;
const esc=s=>String(s).replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const nb=document.createElement("button");nb.className="nav-link";nb.type="button";nb.dataset.pageTarget="commander";nb.innerHTML='<span class="nav-icon" aria-hidden="true">✳</span><span>القائد العصبي</span>';nav.insertBefore(nb,nav.querySelector('[data-page-target="settings"]'));
const page=document.createElement("section");page.className="page-section neural-page";page.dataset.page="commander";page.hidden=true;page.innerHTML=[
'<div class="neural-heading"><div><span class="eyebrow">FLEET COMMANDER · NEURAL CORE</span><h2>القائد معك على الطريق</h2><p>محادثة Groq اختيارية؛ نواة قرارات الرحلات مستقلة عن النموذج.</p></div><span class="neural-state" id="neural-state"><i></i> غير متصل</span></div>',
'<div class="neural-layout"><section class="neural-console"><div class="neural-orb-wrap"><div class="neural-orb" id="neural-orb"><span></span><b></b><i></i></div><div class="orb-caption"><strong>NEURAL COMMAND</strong><small id="orb-caption">بانتظار الاتصال</small></div></div>',
'<div class="model-line"><span>النموذج النشط</span><strong id="active-model">لم يتم الاختيار</strong></div><div class="chat-log" id="chat-log" aria-live="polite"><article class="chat-message assistant-message"><b>القائد</b><p>أضف مفتاح Groq من الإعدادات، اختبر النماذج، ثم ابدأ المحادثة. لا توجد قاعدة بيانات متصلة في هذه النسخة.</p></article></div>',
'<div class="chat-controls"><textarea id="commander-input" rows="2" maxlength="4000" placeholder="اكتب سؤالك للقائد..." aria-label="رسالتك"></textarea><div class="chat-actions"><button class="button button-primary" id="commander-send" type="button">إرسال</button><button class="button button-secondary" id="commander-read" type="button">اقرأ آخر رد</button><button class="button button-secondary" id="commander-stop" type="button">إيقاف الصوت</button></div><p class="field-hint">النطق عبر محرك الجهاز؛ جودة الصوت تختلف حسب المتصفح.</p></div></section>',
'<aside class="neural-side"><section class="neural-card"><div class="card-heading"><span>01 / سياق البيانات</span><b>إدخال يدوي</b></div><h3>معلومات تريد من القائد قراءتها</h3><p>ألصق ملخصًا أو بيانات تشغيلية غير حساسة؛ سيُرسل النص إلى Groq مع سؤالك.</p><textarea id="commander-context" rows="7" maxlength="6000" placeholder="ملخص الشيفت أو الرحلات أو المصروفات المؤكدة..."></textarea><small class="context-status">لا توجد قاعدة بيانات متصلة؛ لا توجد بيانات تلقائية للقراءة.</small></section>',
'<section class="neural-card"><div class="card-heading"><span>02 / تشخيص النموذج</span><b>اختبار حي</b></div><h3>نتائج فحص النماذج</h3><p>يجلب الكتالوج ويختبر النماذج النصية بالتتابع. قد تُستهلك حصة API أو تظهر حدود المعدل.</p><div class="scan-progress" id="scan-progress">لم يبدأ الاختبار</div><ol class="model-results" id="model-results"><li>أضف المفتاح أولًا.</li></ol></section></aside></div>'
].join("");main.appendChild(page);
const card=document.createElement("section");card.className="neural-settings-card";card.innerHTML=[
'<div class="card-heading"><span>GROQ · API SETTINGS</span><b>اختياري</b></div><h3>ربط مفتاح Groq</h3><p>أدخل المفتاح على جهازك؛ لن يُكتب في ملفات المشروع أو يُرسل إلى GitHub.</p>',
'<label class="key-label" for="groq-key">مفتاح API</label><div class="key-row"><input id="groq-key" type="password" autocomplete="off" spellcheck="false" placeholder="gsk_..."><button class="button button-secondary" id="toggle-key" type="button">إظهار</button></div>',
'<label class="remember-key"><input id="remember-key" type="checkbox" checked> حفظ المفتاح في هذا المتصفح</label>',
'<p class="security-warning">تحذير: localStorage ليس خزنة أسرار؛ أي JavaScript يعمل على النطاق نفسه قد يقرأ المفتاح. استخدم جهازًا موثوقًا ومفتاحًا مخصصًا.</p>',
'<div class="key-actions"><button class="button button-primary" id="save-key" type="button">حفظ المفتاح محليًا</button><button class="button button-secondary" id="clear-key" type="button">مسح المفتاح</button><button class="button button-secondary" id="test-groq" type="button">اختبار جميع النماذج</button></div>',
'<p class="key-status" id="key-status" role="status">لم تتم إضافة مفتاح.</p><p class="field-hint">الاتصال مباشر من المتصفح إلى Groq؛ وهذا يعني إرسال ما تكتبه إلى خدمة خارج مصر. لا تضع بيانات شخصية أو حساسة.</p>'
].join("");settings.appendChild(card);
const $=id=>document.getElementById(id), keyInput=$("groq-key"), remember=$("remember-key"), keyStatus=$("key-status"), progress=$("scan-progress"), results=$("model-results"), active=$("active-model"), log=$("chat-log"), input=$("commander-input"), context=$("commander-context"), send=$("commander-send"), test=$("test-groq");
let apiKey="",selected="",scan=false,scanCtl=null,busy=false,history=[],last="";
try{apiKey=localStorage.getItem(KEY)||"";selected=localStorage.getItem(MODEL)||"";}catch{}
if(apiKey){keyInput.value=apiKey;keyStatus.textContent="يوجد مفتاح محفوظ؛ اختبره للتحقق.";}
if(selected){active.textContent=selected;}
function state(label,status){const el=$("neural-state");el.dataset.state=status;el.innerHTML="<i></i> "+esc(label);$("orb-caption").textContent=label;$("neural-orb").classList.toggle("is-active",status==="ready"||status==="thinking");$("neural-orb").classList.toggle("is-thinking",status==="thinking");}
function message(role,text){const a=document.createElement("article");a.className="chat-message "+(role==="assistant"?"assistant-message":"user-message");const b=document.createElement("b"),p=document.createElement("p");b.textContent=role==="assistant"?"القائد":"أنت";p.textContent=text;a.append(b,p);log.appendChild(a);log.scrollTop=log.scrollHeight;}
function key(){return keyInput.value.trim()||apiKey;}
function headers(k){return {"Authorization":"Bearer "+k,"Content-Type":"application/json"};}
function eligible(a){return a.filter(x=>x&&typeof x.id==="string"&&!/(whisper|tts|speech|audio|embed|moderation|guard)/i.test(x.id));}
async function request(url,opts,ms){const c=new AbortController(),timer=setTimeout(()=>c.abort(),ms),external=opts.signal;const abort=()=>c.abort();if(external){if(external.aborted)c.abort();else external.addEventListener("abort",abort,{once:true});}try{return await fetch(url,{...opts,signal:c.signal});}finally{clearTimeout(timer);if(external)external.removeEventListener("abort",abort);}}
async function testModel(m,k,signal){const t=performance.now();try{const r=await request("https://api.groq.com/openai/v1/chat/completions",{method:"POST",headers:headers(k),body:JSON.stringify({model:m.id,messages:[{role:"user",content:"أجب بكلمة واحدة: جاهز"}],max_tokens:12,temperature:0}),signal},12000);const ms=Math.round(performance.now()-t);if(!r.ok)return{id:m.id,ok:false,ms,status:r.status};const j=await r.json();return{id:m.id,ok:typeof j.choices?.[0]?.message?.content==="string"&&!!j.choices[0].message.content.trim(),ms,status:"EMPTY"};}catch(e){return{id:m.id,ok:false,ms:Math.round(performance.now()-t),status:e.name==="AbortError"?"ABORTED":"NETWORK"};}}
async function scanModels(){
 const k=key();
 if(!k){keyStatus.textContent="أدخل المفتاح أولًا.";return;}
 if(scan){
  const activeScan=scanCtl;
  scan=false;
  scanCtl=null;
  activeScan?.abort();
  test.textContent="اختبار جميع النماذج";
  progress.textContent="تم إيقاف الفحص.";
  state("تم إيقاف الفحص","unknown");
  return;
 }
 scan=true;
 const controller=new AbortController();
 scanCtl=controller;
 test.textContent="إيقاف الاختبار";
 results.replaceChildren();
 progress.textContent="جارٍ جلب كتالوج Groq...";
 state("يفحص النماذج","thinking");
 try{
  const r=await request("https://api.groq.com/openai/v1/models",{method:"GET",headers:{"Authorization":"Bearer "+k},signal:controller.signal},15000);
  if(!r.ok){progress.textContent=r.status===401?"المفتاح غير صالح (401).":"تعذر جلب الكتالوج ("+r.status+").";state("فشل التحقق","error");return;}
  const j=await r.json(),models=eligible(Array.isArray(j.data)?j.data:[]);
  if(!models.length){progress.textContent="لم يُعثر على نماذج نصية مرشحة.";state("لا توجد نماذج","error");return;}
  const done=[];
  for(let i=0;i<models.length;i++){
   if(controller.signal.aborted)break;
   progress.textContent="اختبار "+(i+1)+" من "+models.length+": "+models[i].id;
   const x=await testModel(models[i],k,controller.signal);
   if(controller.signal.aborted)break;
   done.push(x);
   const li=document.createElement("li");
   li.dataset.ok=String(x.ok);
   li.innerHTML="<span>"+esc(x.id)+"</span><b>"+(x.ok?x.ms+" ms":"فشل "+esc(x.status))+"</b>";
   results.appendChild(li);
  }
  if(controller.signal.aborted){progress.textContent="أُوقف الفحص قبل بدء طلب نموذج آخر.";state("تم إيقاف الفحص","unknown");return;}
  const good=done.filter(x=>x.ok).sort((a,b)=>a.ms-b.ms);
  if(good.length){
   selected=good[0].id;
   active.textContent=selected;
   try{localStorage.setItem(MODEL,selected);}catch{}
   let select=$("model-choice");
   if(!select){select=document.createElement("select");select.id="model-choice";active.after(select);}
   select.replaceChildren();
   good.forEach(x=>{const o=document.createElement("option");o.value=x.id;o.textContent=x.id+" — "+x.ms+" ms";select.appendChild(o);});
   select.value=selected;
   select.onchange=()=>{selected=select.value;active.textContent=selected;try{localStorage.setItem(MODEL,selected);}catch{}};
   progress.textContent="اكتمل الفحص: "+good.length+" ناجح من "+done.length+". اختير الأسرع استجابة، لا الأذكى مطلقًا.";
   state("متصل وجاهز","ready");
  }else{
   progress.textContent="لم ينجح أي نموذج من "+done.length+".";
   state("لم ينجح أي نموذج","error");
  }
 }catch(e){
  if(controller.signal.aborted){
   if(scanCtl===controller){progress.textContent="أُوقف الفحص.";state("تم إيقاف الفحص","unknown");}
  }else{
   progress.textContent="تعذر الاتصال؛ تحقق من الشبكة أو CORS.";
   state("غير متصل","error");
  }
 }finally{
  if(scanCtl===controller){
   scan=false;
   scanCtl=null;
   test.textContent="اختبار جميع النماذج";
  }
 }
}
function saveKey(){const v=keyInput.value.trim();if(!v){keyStatus.textContent="أدخل المفتاح أولًا.";return;}apiKey=v;if(remember.checked){try{localStorage.setItem(KEY,apiKey);keyStatus.textContent="حُفظ محليًا؛ التخزين غير مشفر.";}catch{keyStatus.textContent="تعذر الحفظ؛ المفتاح للجلسة الحالية فقط.";}}else{try{localStorage.removeItem(KEY);}catch{}keyStatus.textContent="المفتاح محفوظ في الذاكرة لهذه الجلسة فقط.";}state("المفتاح أُضيف ولم يُختبر","unknown");}
function clearKey(){const activeScan=scanCtl;scan=false;scanCtl=null;activeScan?.abort();test.textContent="اختبار جميع النماذج";apiKey="";keyInput.value="";selected="";history=[];last="";try{localStorage.removeItem(KEY);localStorage.removeItem(MODEL);}catch{}active.textContent="لم يتم الاختيار";$("model-choice")?.remove();keyStatus.textContent="تم مسح المفتاح المحفوظ؛ وأُوقف فحص النماذج الجاري.";state("غير متصل","unknown");}
async function sendMessage(){const q=input.value.trim(),k=key();if(!q||busy)return;if(!k){message("assistant","أضف مفتاح Groq من الإعدادات أولًا.");return;}if(!selected){message("assistant","اختبر النماذج أولًا لاختيار نموذج متوافق.");return;}busy=true;send.disabled=true;input.value="";message("user",q);state("يفكر الآن","thinking");const ctx=context.value.trim();const system=["أنت القائد الذكي Fleet Commander. أجب بالعربية المصرية الواضحة ما لم يطلب المستخدم لغة أخرى.","أنت مستشار ومفسر للبيانات فقط. لا تدّع الوصول إلى قاعدة بيانات غير متصلة أو تنفيذ إجراء.","افصل VERIFIED وINFERRED وPROPOSED وUNKNOWN. لا تخترع أرقامًا أو بيانات.","لا تتخذ قرار قبول رحلة بدل النواة الحتمية، ولا تنفذ أوامر Uber أو DiDi.",ctx?"سياق يدوي غير موثق تلقائيًا:\n"+ctx.slice(0,6000):"لا يوجد سياق بيانات متصل؛ اطلب البيانات الناقصة."].join("\n\n");history.push({role:"user",content:q});try{const r=await request("https://api.groq.com/openai/v1/chat/completions",{method:"POST",headers:headers(k),body:JSON.stringify({model:selected,messages:[{role:"system",content:system},...history.slice(-12)],max_tokens:700,temperature:.25})},35000);if(!r.ok)throw Error("HTTP_"+r.status);const j=await r.json(),a=j.choices?.[0]?.message?.content;if(typeof a!=="string"||!a.trim())throw Error("EMPTY");last=a.trim();history.push({role:"assistant",content:last});message("assistant",last);state("متصل · "+selected,"ready");}catch(e){history.pop();message("assistant",e.message.startsWith("HTTP_")?"رفض Groq الطلب ("+e.message.slice(5)+").":"تعذر الاتصال؛ تحقق من المفتاح أو الشبكة أو CORS.");state("تعذر الرد","error");}finally{busy=false;send.disabled=false;input.focus();}}
function speak(){if(!last||!("speechSynthesis"in window)){keyStatus.textContent=last?"النطق غير مدعوم.":"لا يوجد رد لقراءته.";return;}speechSynthesis.cancel();const u=new SpeechSynthesisUtterance(last);u.lang="ar-EG";u.rate=.94;speechSynthesis.speak(u);}
$("save-key").onclick=saveKey;$("clear-key").onclick=clearKey;$("toggle-key").onclick=()=>{keyInput.type=keyInput.type==="password"?"text":"password";$("toggle-key").textContent=keyInput.type==="password"?"إظهار":"إخفاء";};test.onclick=scanModels;send.onclick=sendMessage;input.onkeydown=e=>{if(e.key==="Enter"&&!e.shiftKey){e.preventDefault();sendMessage();}};$("commander-read").onclick=speak;$("commander-stop").onclick=()=>{if("speechSynthesis"in window)speechSynthesis.cancel();};nb.onclick=()=>state(selected?"جاهز · "+selected:"بانتظار الاتصال",selected?"ready":"unknown");
})();