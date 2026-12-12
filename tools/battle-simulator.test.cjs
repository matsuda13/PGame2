// 実行前に .\gradlew.bat :app:compileJava --offline でJava版をビルドする。
// 実行: node tools/battle-simulator.test.cjs
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict'),{execFileSync}=require('node:child_process');
const root=path.resolve(__dirname,'..'),html=fs.readFileSync(path.join(__dirname,'battle-simulator.html'),'utf8');
const script=html.match(/<script id="battle-engine">([\s\S]*?)<\/script>/)[1];
const context=vm.createContext({});vm.runInContext(script,context);const sim=context.BattleSim;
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
for(const c of cases)sim.validate(c);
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
   for(var e:events)System.out.println("E\\t"+e.seconds()+"\\t"+e.playerActs()+"\\t"+e.type()+"\\t"+e.amount());
  }
 }
}`;
fs.writeFileSync(path.join(dir,'Oracle.java'),java);
const output=execFileSync('java',['--class-path',path.join(root,'app/build/classes/java/main'),path.join(dir,'Oracle.java'),path.join(dir,'cases.tsv')],{encoding:'utf8',maxBuffer:30*1024*1024});
const expected=[];for(const line of output.trim().split(/\r?\n/)){const v=line.split('\t');if(v[0]==='R')expected.push({outcome:v[1],seconds:Number(v[2]),playerHp:Number(v[3]),enemyHp:Number(v[4]),hpAfter:Number(v[5]),events:[]});else expected.at(-1).events.push({seconds:Number(v[1]),playerActs:v[2]==='true',type:v[3],amount:Number(v[4])});}
assert.equal(expected.length,cases.length);
for(let i=0;i<cases.length;i++){const actual=sim.simulate(cases[i],cases[i].seed,true),want=expected[i];for(const key of ['outcome','seconds','playerHp','enemyHp','hpAfter'])assert.equal(actual[key],want[key],'case '+i+' '+key);assert.equal(actual.events.length,want.events.length,'case '+i+' events');for(let j=0;j<want.events.length;j++)for(const key of ['seconds','playerActs','type','amount'])assert.equal(actual.events[j][key],want.events[j][key],'case '+i+' event '+j+' '+key);}
// 回避・入力不正・境界は戦闘を生成しないためHTML側で別途検証する。
for(const money of [0,1,131]){const c={...config({toughness:0},{},'ABANDON_PLUN'),plun:money};sim.validate(c);const r=sim.simulate(c);assert.equal(r.plunAfter,Math.floor(money/2));assert.equal(r.hpLoss,0);assert.equal(r.outcome,'AVOIDED');}
assert.throws(()=>sim.validate(config({toughness:0})));assert.throws(()=>sim.validate(config({normalHp:101,maxHp:100})));assert.throws(()=>sim.validate(config({speed:0})));assert.throws(()=>sim.validate(config({attack:1.5})));assert.throws(()=>sim.validate(config({normalHp:2147483647,maxHp:2147483647,toughness:2147483647})));
assert.equal(sim.expression(.25),'余裕そう');assert.equal(sim.expression(.250001),'冷や汗');assert.equal(sim.expression(.75),'冷や汗');assert.equal(sim.expression(.750001),'青ざめてプルプル');
const guaranteed=sim.simulate(config({speed:75},{speed:75},'ESCAPE',7189),7189,true);assert.equal(guaranteed.escapeAttempts,6);assert.equal(guaranteed.outcome,'ESCAPED');
console.log('PASS: '+cases.length+' Java/HTML differential cases (all events, times, damage, HP and outcomes), plus input/avoidance/guarantee/expression checks.');
