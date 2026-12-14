// Offline reference fixture builder. Run with Node from the Android project directory.
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const zlib = require('node:zlib');
const crypto = require('node:crypto');
const script = fs.readFileSync('../JPX-PLUS/JPX-PLUS.user.js', 'utf8');

/** Extracts a verified source interval [start, end) for the reference evaluator. Callers: oracle setup. */
function section(start, end) {
    const i = script.indexOf(start), j = script.indexOf(end, i + start.length);
    if (i < 0 || j < 0) throw Error(start);
    return script.slice(i, j);
}
const oracle = vm.createContext({cfgBattle:{}, jpxUtils: {createToast(message) {if (!String(message).startsWith("Error: 保护暂停：")) throw Error(message);}}, ns: {}, conditionsObj: null,
    readyNext: '', t: (_, options) => options?.message ?? options?.reason, jpxPanelManager: {updateContent(){}, setBackground(){}, dispatchState(){}},
    prefix: '', localStorage: {}, getManagedSpellType: () => 'cold'});
vm.runInContext(section('const spellsDamageObj =', 'const PLAYER_EFFECTS') +
    section('function checkEffectTurns(', 'function doTargetedSpell(') +
    section('function doTargetedSpell(', '//Battle Record') +
    section('function doSpellsDebuffGoNext(', 'function doToggleGoNext(') +
    section('ns.inRange = function', 'ns.getValueByPath =') +
    section('ns.toRegExp = function','ns.keyCaptureController =') +
    'Object.assign(jpxUtils, ns); this.check = checkConditions; this.run = actionManager; this.types = bossTypes;', oracle);

const fields = {pLevel:'level', roundCurrent:'round', roundLeft:'left', roundTotal:'rounds',
    monsters:'enemies', activeMonsters:'alive', defeatedMonsters:'defeated', bosses:'bosses', activeBosses:'activeBosses',
    defeatedBosses:'defeatedBosses', mLevel:'monsterLevel', tPowerLevel:'power'};
const fractions = {pHP:'hp', pMP:'mp', pSP:'sp', tHP:'targetHP', tMP:'targetMP', tSP:'targetSP'};
const named = {world:'world', pMaxSpellType:'element', battleTypes:'scene', difficulty:'difficulty', tTypes:'category', tClasses:'family'};
const effects = {pEffects:'buff', pIgnoredEffects:'buff', tEffects:'effect', tIgnoredEffects:'effect', pEffectStacks:'stacks', tEffectStacks:'layers'};
const actions = {pActionHistory:'seenAt', pActionCooldown:'cooldown', pActionCounts:'uses', pTotalActionCounts:'totalUses'};
const tier = name => /^T[1-3]$/.test(name) ? 'Elemental tier ' + name[1] : name;
const quote = value => JSON.stringify(value);
const call = (fn,...args) => fn+'('+args.join(', ')+')';
const range = (expr, lo, hi) => call('between',expr,lo,hi);
const all = exprs => exprs.length ? '('+exprs.join(' and ')+')' : 'true';
const any = exprs => exprs.length ? '('+exprs.join(' or ')+')' : 'false';
const missing = 'best(false, 0)';

/** Rebuilds one named condition with native editor operations. Callers: nativeProgram and condition probes. */
function predicate({key, value:v, offset=[0,0], matched=[1,1]}) {
    let expr;
    if (fields[key]) expr = range(fields[key], ...v);
    else if (fractions[key]) expr = range(fractions[key], v[0]*100, v[1]*100);
    else if (key === 'pOC') expr = range('oc',v[0]*10,v[1]*10);
    else if (key === 'floor') expr = '(not scene("Tower") or '+range('floor',...v)+')';
    else if (named[key]) expr = any(v.map(x => call(named[key],quote(x))));
    else if (key === 'pSpiritStatus') expr = v ? 'stance' : '(not stance)';
    else if (key === 'tDaysSinceUpdate') expr = range('age',...v);
    else if (key === 'tIndex') {
        const pos = n => n >= 0 ? Math.max(1,n) : '(enemies + '+(n+1)+')';
        expr = range('slot',pos(v[0]),pos(v[1]));
    } else if (key === 'tName') {
        const regex = v.match(/^\/(.*?)\/([im]*)$/);
        expr = regex ? call('matches', quote('(?'+(regex[2] || '-i')+')'+regex[1])) : call('contains',quote(v));
    } else if (key === 'mWithoutEffects') {
        expr = range(call('count',any(v.slice(2).map(x => call('effect',quote(x))+' < 0'))),v[0],v[1]);
    } else if (effects[key]) {
        expr = all(v.slice(2).map(x => {
            const comparison = call('default',range(call(effects[key],quote(x)),v[0],v[1]),'true');
            return key.includes('Ignored') ? '(not '+comparison+')' : comparison;
        }));
    } else if (actions[key]) {
        expr = all(v.slice(2).map(x => {
            const name = quote(tier(x));
            if (key === 'pActionHistory') return call('seenAt',name,v[0],v[1]);
            let reading = call(actions[key],name);
            if (key === 'pActionCooldown') reading = call('default',reading,call('if',call('listed',name),9999,missing));
            return range(reading,v[0],v[1]);
        }));
    } else throw Error('Unhandled condition '+key);
    if (!key.startsWith('t')) return expr;
    return range(call('near',...offset,call('default',expr,'false')),...matched);
}

/** Builds ordinary ordered blocks and shared observations for a declarative test profile. Callers: record. */
function nativeProgram(profile) {
    const values = [], rows = [], observed = new Map();
    function variable(expr) {
        if (!observed.has(expr)) {
            const name = 'v'+values.length;
            observed.set(expr,name);
            values.push({scope:'let',name,value:expr});
        }
        return observed.get(expr);
    }
    let target = missing, extending = false;
    for (const rule of [...profile.supports, ...profile.attacks].filter(r => !r.disabled)) {
        const pairs = (rule.conditions || []).map(c => [c.key.startsWith('t'),variable(predicate(c))]);
        const global = all(pairs.filter(([t])=>!t).map(([,v])=>v));
        const test = all(pairs.filter(([t])=>t).map(([,v])=>v));
        if (rule.type === 'target') {
            const score = {'Top Down':'-slot','Bottom Up':'slot','Current HP Low to High':'-targetHealth',
                'Current HP High to Low':'targetHealth','Current HP Percent Low to High':'-targetHP',
                'Current HP Percent High to Low':'targetHP'}[rule.priorityRule];
            if (!score) throw Error(rule.priorityRule);
            const candidate = variable(call('if',global,call('best',test,score),missing));
            target = extending ? variable(call('default',target,candidate)) : candidate;
            extending = true;
            continue;
        }
        extending = false;
        const self = ['toggle','stop','item','spellSupport'].includes(rule.type);
        const move = {toggle:rule.name,stop:'Wait',item:'Item',spellSupport:'Spell',smartDebuff:'Spell',
            spellDebuff:'Spell',spellDamage:'Spell',skill:'Skill',normalAttack:'Attack'}[rule.type];
        if (!move) throw Error(rule.type);
        const name = ['Item','Spell','Skill'].includes(move) ? tier(rule.name) : '';
        let when = global, filter;
        if (rule.type === 'smartDebuff') {
            const limit = rule.maxAtFirst ?? 999999;
            when = all([global,'if(defeated <= 1, uses('+quote(name)+') < '+limit+', alive <= '+(rule.minMonstersLeft ?? 10)+')']);
            filter = 'slot == '+variable(call('spread',rule.targetCount ?? 3,rule.tailSkip ?? 0,Boolean(rule.bottomUp),test));
        } else if (!self) filter = all(['slot == '+target,test]);
        else {
            if (pairs.some(([t])=>t)) when = all([when,call('at',target,test)]);
            if (rule.name === 'Spirit') when = all([when,rule.toggled ? 'not stance' : 'stance']);
        }
        rows.push({id:'r'+rows.length,move,choice:name,conditions:[],aim:'First',when,target:filter,
            reason:rule.customMessage || '',group:'',scores:[]});
    }
    return {id:'sample',name:'sample',blocks:rows,variables:{'':{values,guards:[]}},
        worldTags:['Persistent','Isekai'],sceneTags:['General'],
        buildTags:['OneHanded','OneHandedMage','TwoHanded','TwoHandedMage','DualWield','DualWieldMage',
            'Niten','NitenMage','Staff','Unarmed']};
}


const catalog = '../JPX-PLUS-Configs';
const read = p => JSON.parse(fs.readFileSync(p,'utf8').replace(/^\uFEFF/,''));
const modes = new Map(), customProfiles = [];
let grindfest;
const towerVariants=[];
const towerSources = new Set([
    '295446c02c71377ea4fc84a3dd4acf366c3a6391e8b639a27e25a6b5f58a234e',
    'd5cd7a36c27f86880c775e0b29b58c70bf4a5dfe44352ef9f2f4ee9c8c012a59',
    '3c2c87973498e4d859430733dde4903fc5d0c82d9614bec20026e89af4a2d55c',
    '1005c934d95b2027d1605736d1a3a20d04a2bf55375a317abfd6cf2db3f1816e'
]);
/** Records source labels and deduplicates equivalent active rule sequences. Callers: corpus discovery. */
function record(label,profile) {
    const active = Object.fromEntries(['supports','attacks'].map(k => [k,profile[k].filter(r=>!r.disabled)]));
    if (!active.supports.length && !active.attacks.length) return;
    if ([...active.supports,...active.attacks].some(r=>r.type === 'kamisamaniNattaHi')) {customProfiles.push(label); return;}
    const hash = crypto.createHash('sha256').update(JSON.stringify(active)).digest('hex');
    if (!modes.has(hash)) modes.set(hash,{labels:[], profile:active});
    modes.get(hash).labels.push(label);
}
const catalogEntries = read(path.join(catalog,'catalog/index.json')).entries.filter(e=>e.kind === 'battle-mode');
const listedFiles = new Set(catalogEntries.map(e=>path.basename(e.configPath)));
for (const e of catalogEntries) {
    record('catalog #'+e.id+' '+e.mode,read(path.join(catalog,e.configPath)).config[e.mode]);
}
for (const filename of fs.readdirSync(path.join(catalog,'catalog/configs')).sort()) {
    if (listedFiles.has(filename) || !filename.endsWith('.json')) continue;
    const entry = read(path.join(catalog,'catalog/configs',filename));
    if (entry.kind === 'battle-mode') record('archive '+filename.slice(0,12)+' '+entry.mode,entry.config[entry.mode]);
}
for (const entry of fs.readdirSync('../configs/battle',{recursive:true}).sort()) {
    if (!entry.endsWith('.txt')) continue;
    const filename = path.join('../configs/battle',entry);
    const doc = read(filename);
    if (towerSources.has(crypto.createHash('sha256').update(fs.readFileSync(filename)).digest('hex'))) {
        for (const [mode,profile] of Object.entries(doc)) if (profile?.attacks) {
            towerVariants.push({version:path.dirname(entry),auto:entry.includes('帮我'),scene:mode.split('_').at(-1),profile});
        }
    }
    if (crypto.createHash('sha256').update(fs.readFileSync(filename)).digest('hex') ===
        '3cd7477b46a68e4c55eb303f0a874d583bc997b548b7e713ca9227329ff5d409') grindfest = doc.TwoHanded_Battle1000;
    for (const [mode,profile] of Object.entries(doc)) if (profile?.supports && profile?.attacks) record(entry+' / '+mode,profile);
}

const probes = {
    world:['Persistent'], pLevel:[300,500], pMaxSpellType:['cold'], battleTypes:['Arena','Tower'], difficulty:['PFUDOR'],
    roundCurrent:[1,3],roundLeft:[1,2],roundTotal:[4,8],floor:[55,80],pActionCooldown:[0,4,'Cure'],pActionHistory:[1,2,'T2'],
    pActionCounts:[1,2,'Cure'],pTotalActionCounts:[2,4,'Cure'],pHP:[.25,.5],pMP:[.5,.75],pSP:[.25,.5],pOC:[2.5,5],
    pSpiritStatus:true,pEffects:[0,3,'Channeling'],pIgnoredEffects:[0,3,'Channeling','Regen'],pEffectStacks:[2,3,'Channeling'],
    monsters:[3,7],activeMonsters:[2,5],defeatedMonsters:[1,3],bosses:[1,2],activeBosses:[1,1],defeatedBosses:[1,1],
    mLevel:[300,400],mWithoutEffects:[2,5,'Weakened','Imperiled'],tName:'Yggdrasil',tTypes:['Ultimate'],tClasses:['Dragonkin'],
    tPowerLevel:[1000,1300],tIndex:[-3,-1],tHP:[.5,.75],tMP:[.25,.5],tSP:[.5,.75],
    tEffects:[0,4,'Weakened'],tIgnoredEffects:[1,9,'Imperiled'],tEffectStacks:[2,3,'Weakened'],tDaysSinceUpdate:[31,180]
};
const keys = section("const conditionKeys = new Set('","'.split(' '));").split("'")[1].split(' ');
if (keys.length !== Object.keys(probes).length || keys.some(k => !(k in probes))) throw Error('Condition probes diverged from JPX');
const allRules = [...modes.values()].flatMap(m => [...m.profile.attacks,...m.profile.supports]);
const names = [...new Set([...allRules.map(r=>r.name).filter(Boolean).map(n=>({T1:'Freeze',T2:'Blizzard',T3:'Fimbulvetr'}[n] || n)), 'Cure','Blizzard','Imperil','Shatter Strike','Silence','Weaken'])].sort();
const itemNames = new Set(allRules.filter(r=>r.type==='item').map(r=>r.name));
const skills = new Set(allRules.filter(r=>r.type==='skill').map(r=>r.name));
skills.add('Shatter Strike');
const playerStates = [...new Set(allRules.flatMap(r=>(r.conditions||[]).filter(c=>['pEffects','pIgnoredEffects','pEffectStacks'].includes(c.key)).flatMap(c=>c.value.slice(2))))];
const monsterStates = [...new Set(allRules.flatMap(r=>(r.conditions||[]).filter(c=>['tEffects','tIgnoredEffects','tEffectStacks'].includes(c.key)).flatMap(c=>c.value.slice(2))))];
/** Generates reproducible full turns, including unavailable actions and holes between living enemies. Callers: fixture builder. */
function facts(seed) {
    let state = Math.imul(seed+1, 2654435761) >>> 0;
    const rand = n => {state = (Math.imul(state,1664525)+1013904223)>>>0;return Math.floor(state/4294967296*n);};
    const percent = () => (1+rand(4))/4;
    const states = (options,chance) => Object.fromEntries(options.filter(()=>rand(chance)===0).map(k=>[k,{turns:rand(8),stack:1+rand(3)}]));
    const monsters = Array.from({length:1+rand(10)+(seed%2===0?2:0)},(_,i)=>({
        name: seed%7===0 ? "Ordinary "+i : ['Yggdrasil','White Bunneh','Drogon','Skuld','Spike','Gummy','Beast A','Beast B','Beast C','Beast D'][i],
        level: 210+rand(260), isAlive:i===0 || rand(4)!==0, hpPercentage:percent(),mpPercentage:percent(),spPercentage:percent(),
        maxHP: 1000*(1+rand(8)), effectObj:states(monsterStates,3),family:i%2 || seed%6===0?'Beast':'Dragonkin',power:800+rand(750),age:rand(250)
    })).slice(0,10);
    const total = 3 + rand(7), current = 1+rand(total);
    const cooldowns = Object.fromEntries(names.map(name=>[name,rand(6)===0 ? '-' : rand(3)===0 ? rand(7) : 0]));
    // Alternate support-only and offense-heavy turns to exercise priorities beyond replenishment.
    if (seed%4!==0) for (const r of allRules) if (r.type==='item'||r.type==='spellSupport') cooldowns[r.name] = 4;
    if (seed%4===2) for (const r of allRules) if (r.type==='smartDebuff') cooldowns[r.name] = 2;
    const history=Array.from({length:rand(8)},()=>['Attack','Cure','Blizzard','Imperil','Spirit Gem'][rand(5)]);
    const counts=Object.fromEntries([...new Set(history)].map(k=>[k,history.filter(v=>v===k).length]));
    return {scene:['Arena','Tower','Item','Encounter','Battle1000','Colosseum'][seed%6], world:seed%2?'Persistent':'Isekai',
        school:seed%3?'Cold':'Fire', difficulty:seed%3?'PFUDOR':'Normal',floor:45+rand(65),level:180+rand(300),total,current,
        vitals:{hpPercentage:percent(),mpPercentage:percent(),spPercentage:percent(),oc:rand(21)/2},
        stance:!!rand(2),playerEffects:states(playerStates,3),monsters,history,counts,prior:current===1?{}:{Cure:rand(4)},cooldowns};
}

/** Binds observable game facts and records the exact submitted action from JPX's own decision routines. Callers: replay generation. */
function reference(f,profile,counts={}) {
    let result=null, pending=null;
    const monsters=f.monsters.map((m,index)=>({...m,index,type:oracle.types.get(m.name)||'Normal',click(){
        result={name:pending||'Attack',slot:index+1};pending=null;
    }}));
    const activeMonsters=monsters.filter(m=>m.isAlive),bosses=monsters.filter(m=>m.type!=='Normal');
    const control = n=>{result={name:n,slot:0};return true;};
    Object.assign(counts,f.counts,{history:f.history});
    Object.assign(oracle,{battleStyle:'TwoHanded',worldLevel:f.level,spellDamageBonus:{},monstersEffects:{},conditionsObj:null,readyNext:'',isekaiSuffix:f.world==='Isekai'?'_i':'',battleType:f.scene,towerFloor:f.floor,
        roundInfo:{current:f.current,total:f.total},vitals:f.vitals,spiritStatus:f.stance,playerEffectsObj:f.playerEffects,
        monstersObj:{monsters,activeMonsters,bosses,activeBosses:bosses.filter(m=>m.isAlive)},monsterData:f.noDatabase?[]:monsters.map((m,i)=>({maxHP:m.maxHP,id:i+100,name:m.name,level:m.level})),
        allMonsterInfo:Object.fromEntries(monsters.map((m,i)=>['mkey_'+((i+1)%10),{plvl:m.power,monsterClass:m.family,lastUpdate:m.age+1}])),
        actionCounts:counts,combatRecords:{use:Object.fromEntries(names.map(n=>[n,(f.counts[n]||0)+(f.prior[n]||0)]))},
        revenueRecords:{consumable:{}},spellCooldowns:Object.fromEntries(Object.entries(f.cooldowns).filter(([n])=>!itemNames.has(n))),
        itemCooldowns:Object.fromEntries(Object.entries(f.cooldowns).filter(([n])=>itemNames.has(n))),getManagedSpellType:()=>f.school.toLowerCase(),
        localStorage:{getItem:k=>k.includes('Level')?(f.level==null?null:String(f.level)):k.includes('difficulty')?f.difficulty:null},use:control,doToggleGoNext:control,
        cast:n=>{pending=n;control(n);}});
    oracle.jpxUtils.isEmpty = o => !Object.keys(o).length;
    oracle.jpxUtils.daysSince = value => value-1;
    const slotIds={'Scroll of Life':13221,'Mana Gem':10006,'Mana Potion':11295,'Mana Elixir':11299,'Spirit Elixir':11399,
        'Spirit Potion':11395,'Health Gem':10005,'Health Potion':11195,'Health Elixir':11199};
    const store=new Map();
    oracle.sessionStorage={getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)};
    oracle.document={querySelector:()=>null,querySelectorAll: selector => selector.includes('pane_effects') ?
        (f.scrollSpark?[{getAttribute:()=>'/y/e/sparklife_scroll.png'}]:[]) :
        Object.keys(slotIds).filter(k=>f.cooldowns[k]===0).map(k=>({getAttribute:()=>'set_infopane_item('+slotIds[k]+')',click:()=>control(k)})),
        createElement:()=>({setAttribute(){},click(){}})};
    const hit=oracle.run([...profile.supports, ...profile.attacks]);
    return result || (hit?{name:'Wait',slot:0,message:oracle.readyNext}:null);
}
const frames=Array.from({length:72},(_,i)=>facts(i));
const samples=[...modes.values()].map(({labels,profile})=>({labels,program:nativeProgram(profile),expected:frames.map(f=>reference(f,profile))}));
const factory = vm.runInContext(section('function createDefaultRecoveryRules(', 'let cfgStats =') + '; defaultCfgBattle;', oracle);
const factoryFrames = frames.map((original, i) => {
    const f = structuredClone(original);
    if (i % 3 === 0) return f;
    // Force offense, with and without bosses, and exercise each two-handed skill.
    for (const key of Object.keys(f.cooldowns)) f.cooldowns[key] = 4;
    for (const [j,key] of ['Great Cleave','Rending Blow','Shatter Strike'].entries()) {
        f.cooldowns[key] = (i >> j) % 2 ? 0 : 1;
    }
    f.level = i % 4 < 2 ? 280 : 400;
    f.vitals.oc = i % 5 === 0 ? 10 : 2.5 + (i % 8);
    f.counts['Rending Blow'] = i % 2;
    f.stance = i % 4 === 1;
    for (const [j,m] of f.monsters.entries()) {
        m.name = (i % 5 === 1 && j === 0) ? 'Yggdrasil' :
            (i % 5 === 2 && j === 1) ? 'Skuld' : 'Enemy ' + j;
        if ((i + j) % 3 === 1) m.effectObj['Penetrated Armor'] = {turns:4,stack:1};
    }
    return f;
});
const factorySamples = Object.entries(factory).filter(([,p])=>p?.rules?.length).map(([label,p]) => {
    const custom = p.rules.findIndex(r=>r.type === 'kamisamaniNattaHi');
    let extraBlocks;
    if (custom !== -1) {
        const rule = p.rules[custom];
        const hash = crypto.createHash('sha256').update(rule.code).digest('hex');
        if (custom !== p.rules.length-1 || hash !== '6a35c3a0861b6d2292604c102be39a476fd7ec3e5dfad1075b216b0ebb8935b4') {
            throw Error('Review the custom actions in factory mode ' + label);
        }
        extraBlocks = 'factory-two-handed.rules';
    }
    const prefix = custom === -1 ? p.rules : p.rules.slice(0,custom);
    return {labels:[label],program:nativeProgram({supports:[],attacks:prefix}),extraBlocks,
        expected:factoryFrames.map(f=>reference(f,{supports:[],attacks:p.rules}))};
});
const checks=Object.entries(probes).map(([key,value])=>{
    const cond={key,value};
    if (key.startsWith('t')) Object.assign(cond,{offset:[-1,1],matched:[1,2]});
    const profile={supports:[],attacks:[{type:'target',priorityRule:'Top Down',conditions:[cond]},{type:'normalAttack',conditions:[]}]};
    return {labels:[key],program:nativeProgram(profile),expected:frames.map(f=>reference(f,profile))};
});
if (!grindfest) throw Error('Review the grindfest reference source before running its custom actions.');
const sequences=[];
for (let seed=0; seed<48; seed++) {
    const f=facts(seed);
    f.scene='Battle1000';f.current=seed%2?200:199;f.total=1000;f.history=[];f.counts={};f.prior={};
    f.vitals={hpPercentage:1,mpPercentage:1,spPercentage:1,oc:8};f.stance=false;
    for (const n of names) f.cooldowns[n]=4;
    for (const n of ['Shatter Strike','Rending Blow','Weaken','Silence']) f.cooldowns[n]=0;
    f.monsters=Array.from({length:10},(_,i)=>({...structuredClone(f.monsters[i%f.monsters.length]),name:'Mob '+i,isAlive:true}));
    for (const [i,m] of f.monsters.entries()) {
        m.spPercentage=seed%3===0 && i===2?1:0.5;
        m.effectObj={};
        m.maxHP+=i*50;
    }
    const turns=[], counts={};
    for (let step=0;step<9;step++) {
        const input=structuredClone(f), expected=reference(f,grindfest,counts);
        turns.push({input,expected});
        if (!expected || expected.name==='Wait') break;
        const {name,slot}=expected;
        f.history.unshift(name);f.counts[name]=(f.counts[name]||0)+1;f.lastSlot=slot;
        const width=name==='Rending Blow' || name==='Shatter Strike'?5:3;
        const start=Math.max(0,slot-1-Math.floor(width/2));
        for (const [i,m] of f.monsters.entries()) if (i>=start && i<start+width) {
            if (name==='Rending Blow' && (i+seed)%3!==0) m.effectObj['Penetrated Armor']={turns:5,stack:1};
            if (name==='Silence') m.effectObj.Silenced={turns:4,stack:1};
            if (name==='Weaken' && (i+seed)%2===0) m.effectObj.Weakened={turns:4,stack:1};
            if (name==='Shatter Strike') m.isAlive=false;
        }
        if (name==='Attack' || !f.monsters.some(m=>m.isAlive)) break;
    }
    sequences.push(turns);
}
const grindSupport={...nativeProgram({supports:grindfest.supports,attacks:[]}),
    worldTags:['Persistent'],buildTags:['Staff'],sceneTags:['Battle1000']};
/** Constructs the same equipment, hotbar, buffs and monster observations as the tower reference turn.
 * Callers: historical tower and item replay generation.
 */
function towerTurn(o,scene) {
    const f=facts(0), spellNames=['Great Cleave','Rending Blow','Shatter Strike','Scan','Sleep','Weaken','Silence','Slow','Blind','Drain',
        'Paradise Lost','Banishment','Cure','Full-Cure','Regen','Haste','Heartseeker','Protection','Shadow Veil','Spark of Life','Absorb','Spirit Shield'];
    f.scene=scene;f.level=o.noPlayer?null:300;f.world='Isekai';f.difficulty='PFUDOR';f.stance=false;
    f.current=o.round??1;f.total=o.final?1:100;f.floor=0;f.noDatabase=o.noDatabase;f.scrollSpark=o.scrollSpark;
    f.vitals={hpPercentage:o.hp??1,mpPercentage:o.mp??1,spPercentage:o.sp??1,oc:o.oc??10};
    f.history=o.priorWeapons?['Attack','Shatter Strike','Rending Blow']:[];f.counts=o.priorWeapons?{'Rending Blow':1,'Shatter Strike':1,Attack:7}:{};
    f.prior={};
    f.cooldowns=Object.fromEntries(spellNames.map((n,i)=>[n,o.noSpells?'-':o.weaponCooldown&&i<3?3:0]));
    for(const n of o.items??[])f.cooldowns[n]=0;
    const buffs=['Spark of Life','Heartseeker','Regen','Protection','Hastened','Shadow Veil','Absorbing Ward','Regeneration','Replenishment','Refreshment'];
    f.playerEffects=Object.fromEntries(buffs.filter(n=>!o.noSpark||n!=='Spark of Life').map(n=>[n,{turns:9999,stack:1}]));
    if(o.cloak)f.playerEffects['Cloak of the Fallen']={turns:5,stack:1};
    f.monsters=Array.from({length:o.count??10},(_,i)=>{
        const statuses=[...(o.controlled?['Stunned']:[]),...(o.sleeping&&i<3?['Asleep']:[]),...(o.armor?['Penetrated Armor']:[]),
            ...(o.burning?['Burning Soul']:[]),...(o.debuffed?['Weakened','Silenced','Slowed','Blinded']:[])];
        return {name:'Fixture '+i,isAlive:true,level:300+(o.gap??200),hpPercentage:o.monsterHP??1,mpPercentage:1,spPercentage:1,maxHP:100000,
            effectObj:Object.fromEntries(statuses.map(n=>[n,{turns:n==='Stunned'?3:5,stack:1}]))};
    });
    return f;
}
const towerCases=read('app/src/test/resources/battle-tactics/1.9-decisions.json').filter(row=>!row.input.defendDisabled);
if (towerVariants.length!==8) throw Error('Review the tower sample revisions.');
const towerReplays=towerVariants.map(({profile,...variant})=>({...variant,cases:towerCases.map(({input,case:label})=>{
    const action=reference(towerTurn(input,variant.scene),profile);
    return {input,label,decision:action?.name+(action?.slot?' @'+action.slot:'')};
})}));
const out={factorySamples,factoryFrames,towerReplays,sequences,grindSupport,frames,samples,checks,itemNames:[...itemNames],skills:[...skills]};
fs.writeFileSync('app/src/test/resources/battle-tactics/catalog-replays.json.gz',zlib.gzipSync(JSON.stringify(out)));
console.log(JSON.stringify({profiles:samples.length,bindings:samples.flatMap(s=>s.labels).length,conditions:checks.length,frames:frames.length,factory:factorySamples.map(s=>s.labels[0]),
    actions:[...new Set(samples.flatMap(s=>s.expected.map(x=>x?.name)))],customProfiles:customProfiles.length}));
