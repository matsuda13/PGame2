// 実行前に .\gradlew.bat :app:compileJava --offline でJava版をビルドする。
// 実行: node tools/battle-simulator.test.cjs
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict'),{execFileSync,spawn}=require('node:child_process');
const root=path.resolve(__dirname,'..'),html=fs.readFileSync(path.join(__dirname,'battle-simulator.html'),'utf8');
// 実サーバーを起動し、HTTP経由の入力・出力とJavaの直接実行を照合する。
async function main(){
const server=spawn('java',['--class-path',path.join(root,'app/build/classes/java/main'),'pgame2.battle.simulator.BattleSimulatorServer',path.join(__dirname,'battle-simulator.html'),'--no-browser'],{stdio:['ignore','pipe','inherit']});
try{
const url=await new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(Error('Server startup timed out')),15000);server.on('error',reject);server.on('exit',code=>reject(Error('Server exited: '+code)));server.stdout.on('data',chunk=>{const m=chunk.toString().match(/http:\/\/127\.0\.0\.1:\d+\//);if(m){clearTimeout(timer);resolve(m[0]);}});});
async function request(route,c,expected=200,headers={}){const params=new URLSearchParams();if(c)for(const [k,v] of Object.entries(c)){if(v&&typeof v==='object')for(const [key,value] of Object.entries(v))params.set(k+'.'+key,value);else params.set(k,v);}const r=await fetch(url+'api/'+route,c?{method:'POST',body:params,headers}:{headers});assert.equal(r.status,expected,route);return r.json();}
const meta=await request('metadata');const sim={BASE:meta.base,PRESETS:meta.presets};
const fighter=(values={})=>({...sim.BASE,...values});
const config=(player={},enemy={},strategy='FIGHT',seed=7189)=>({player:fighter(player),enemy:fighter(enemy),strategy,seed,runs:1,plun:131});
const cases=[];
// 全プリセット・3戦法・体力境界に加え、能力の組み合わせをJavaの実イベント列と比較する。
for(const enemy of sim.PRESETS)for(const strategy of ['FIGHT','CAUTIOUS','ESCAPE'])for(const hp of [49,50,75,100])cases.push(config({normalHp:hp},enemy,strategy));
cases.push(config({speed:1},{speed:1}));
cases.push(config({attack:1,armor:999,regeneration:2,heavyStrike:3,frenzy:2,firstStrike:2,counter:3,speed:250},{attack:10,armor:999,regeneration:2,heavyStrike:5,frenzy:3,firstStrike:2,counter:2,speed:150}));
cases.push(config({attack:20,firstStrike:2,heavyStrike:3,speed:100},{defense:10,armor:2,speed:1}));
cases.push(config({attack:1,regeneration:190,heavyStrike:99,frenzy:2,speed:100},{attack:140,defense:0,speed:150},'CAUTIOUS'));
cases.push(config({counter:500,speed:50},{attack:1,speed:100},'ESCAPE'));
cases.push(config({counter:500,speed:50},{attack:500,speed:100},'ESCAPE'));
cases.push(config({attack:2147483647,firstStrike:2147483647,frenzy:2147483647,speed:100},{defense:2147483647,armor:2147483647,speed:1}));
cases.push(config({normalHp:51,maxHp:101,toughness:1},{attack:30},'FIGHT'));
for(const difference of [-25,0,1,25,99,100,125])for(const seed of [0,1,42,7189,2147483647])cases.push(config({speed:100+Math.max(0,difference)},{speed:100+Math.max(0,-difference)},'ESCAPE',seed));

const keys=['normalHp','maxHp','attack','defense','toughness','speed','armor','regeneration','heavyStrike','frenzy','firstStrike','counter'];
const dir=path.join(root,'app/build/balance-simulator');fs.mkdirSync(dir,{recursive:true});
fs.writeFileSync(path.join(dir,'cases.tsv'),cases.map(c=>[...keys.map(k=>c.player[k]),...keys.map(k=>c.enemy[k]),c.strategy,c.seed].join('\t')).join('\n'));
// Oracleはアプリの戦闘クラスをそのまま呼ぶ。計算式を検証側に複製しない。
const java=`import pgame2.battle.*;
import java.nio.file.*;
import java.util.*;
class Oracle {
 static BattleFighter fighter(String[] v,int o){return new BattleFighter("test",Integer.parseInt(v[o]),new BattleStats(Integer.parseInt(v[o+2]),Integer.parseInt(v[o+3]),Integer.parseInt(v[o+4]),Integer.parseInt(v[o+5])),new BattleAbilities(Integer.parseInt(v[o+6]),Integer.parseInt(v[o+7]),Integer.parseInt(v[o+8]),Integer.parseInt(v[o+9]),Integer.parseInt(v[o+10]),Integer.parseInt(v[o+11])));}
 public static void main(String[] args)throws Exception{
  for(String line:Files.readAllLines(Path.of(args[0]))){String[] v=line.split("\\t");var p=fighter(v,0);var b=new AutoBattle(p,fighter(v,12),BattleStrategy.valueOf(v[24]),new Random(Long.parseLong(v[25])));var events=b.advanceTo(100);
   System.out.println("R\\t"+b.outcome()+"\\t"+b.elapsed()+"\\t"+b.playerHp()+"\\t"+b.enemyHp()+"\\t"+p.normalHpAfter(b.playerHp(),Integer.parseInt(v[1])));
   for(var e:events)System.out.println("E\\t"+e.seconds()+"\\t"+e.playerActs()+"\\t"+e.type()+"\\t"+e.amount()+"\\t"+e.playerHp()+"\\t"+e.enemyHp());
  }
 }
}`;
fs.writeFileSync(path.join(dir,'Oracle.java'),java);
const output=execFileSync('java',['--class-path',path.join(root,'app/build/classes/java/main'),path.join(dir,'Oracle.java'),path.join(dir,'cases.tsv')],{encoding:'utf8',maxBuffer:30*1024*1024});
const expected=[];for(const line of output.trim().split(/\r?\n/)){const v=line.split('\t');if(v[0]==='R')expected.push({outcome:v[1],seconds:Number(v[2]),playerHp:Number(v[3]),enemyHp:Number(v[4]),hpAfter:Number(v[5]),events:[]});else expected.at(-1).events.push({seconds:Number(v[1]),playerActs:v[2]==='true',type:v[3],amount:Number(v[4]),playerHp:Number(v[5]),enemyHp:Number(v[6])});}
assert.equal(expected.length,cases.length);
for(let i=0;i<cases.length;i++){const actual=(await request('simulate',{...cases[i],start:0,count:1})).rows[0],want=expected[i];for(const key of ['outcome','seconds','playerHp','enemyHp','hpAfter'])assert.equal(actual[key],want[key],'case '+i+' '+key);assert.equal(actual.events.length,want.events.length,'case '+i+' events');for(let j=0;j<want.events.length;j++)for(const key of ['seconds','playerActs','type','amount','playerHp','enemyHp'])assert.equal(actual.events[j][key],want.events[j][key],'case '+i+' event '+j+' '+key);}

for(const money of [0,1,131]){const c={...config({toughness:0},{},'ABANDON_PLUN'),plun:money};const r=(await request('simulate',{...c,start:0,count:1})).rows[0];assert.equal(r.plunAfter,Math.floor(money/2));assert.equal(r.hpLoss,0);assert.equal(r.outcome,'AVOIDED');}
for(const c of [config({toughness:0}),config({normalHp:101,maxHp:100}),config({speed:0}),config({attack:1.5}),config({normalHp:2147483647,maxHp:2147483647,toughness:2147483647}),config({speed:1000001})])await request('simulate',{...c,start:0,count:1},400);
await request('simulate',{...config(),start:0,count:11},400);
await request('preview',config(),403,{Origin:'https://example.com'});
for(const [ratio,want] of [[.25,'余裕そう'],[.250001,'冷や汗'],[.75,'冷や汗'],[.750001,'青ざめてプルプル']])assert.equal((await request('expression',{ratio})).expression,want);
// 勝敗・残り戦闘HPと通常HPの精算を独立に検証する。
async function trial(c){return (await request('simulate',{...c,start:0,count:1})).rows[0];}
for(const [hp,max,after] of [[100,100,50],[50,100,1],[49,100,0],[80,101,29],[51,101,1],[50,101,0]]){
 const c=config({normalHp:hp,maxHp:max},{attack:1000,speed:100});
 const view=await request('preview',c),r=await trial(c);
 assert.equal(view.playerHp,200);assert.equal(view.hpAfterDefeat,after);
 assert.equal(r.outcome,'DEFEAT');assert.equal(r.hpAfter,after);assert.equal(r.hpLoss,hp-after);
}
for(const [strategy,enemy,outcome] of [['FIGHT',{speed:100,attack:2},'VICTORY'],['ESCAPE',{speed:100,attack:2},'ESCAPED'],['FIGHT',{speed:100,attack:2,armor:1000},'DRAW']]){
 const r=await trial(config({normalHp:1,defense:0},enemy,strategy));
 assert.equal(r.outcome,outcome);assert(r.playerHp<200);assert.equal(r.hpAfter,1);assert.equal(r.hpLoss,0);
}
const custom=config({normalHp:1},{battleHpOverride:168,regeneration:999});
delete custom.enemy.normalHp;delete custom.enemy.maxHp;
assert.equal((await request('preview',custom)).enemyHp,168);
const customRow=await trial(custom);assert.equal(customRow.enemyMax,168);
assert(customRow.events.some(e=>e.type==='REGENERATION'&&e.enemyHp===168));
await request('preview',config({},{battleHpOverride:-1}),400);
const batch=await request('simulate',{...config({}, {}, 'ESCAPE',2147483647),runs:15,start:10,count:5});assert.equal(batch.rows.length,5);assert.equal(batch.rows[0].seed,2147483657);assert.equal(batch.rows[0].events.length,0);
const preview=await request('preview',config({speed:175},{speed:75}));assert.equal(preview.chance,100);assert.equal(preview.playerHp,200);
for(const match of html.matchAll(/<script[^>]*>([\s\S]*?)<\/script>/g))new vm.Script(match[1]);
assert(!html.includes('function simulate('));assert(!html.includes('javaRandom'));
console.log('PASS: '+cases.length+' HTTP/Java cases including full HP event snapshots; validation, batch seeds, presets, avoidance, expression and origin checks.');
}finally{server.kill();}
}
main().catch(error=>{console.error(error);process.exitCode=1;});
