/**
 * Original item artwork, drawn on a 48-unit grid. The Android build uses the exported PNGs directly.
 * To redraw from the repository root: npm install --prefix build/art-tools @resvg/resvg-js@2.6.2
 * then run node tools/render_items.cjs. The item index is generated from the same English names.
 */
const fs = require('node:fs');
const path = require('node:path');
const { Resvg } = require('../build/art-tools/node_modules/@resvg/resvg-js');
const main = path.resolve(__dirname, '../app/src/main');
const ink = '#211C38', ivory = '#FFFEEC', brass = '#70382A';
const tones = {
    ruby: ['#FFB698','#FF3756','#A10B4A','#530E38'],
    blue: ['#8FFAFF','#1DADFF','#2544CC','#172363'],
    green: ['#D0FD80','#23D978','#008258','#0E453D'],
    violet: ['#FBD3FF','#C675FD','#6331C1','#371B6E'],
    ice: ['#E4FFFF','#81E9FF','#2183C4','#0D4778'],
    teal: ['#BBFFF0','#26E0CB','#067E91','#0B475D'],
    fire: ['#FFE986','#FF8B22','#ED3524','#8F1927'],
    sun: ['#FFFAD4','#FFE455','#F38021','#8D3A19'],
    night: ['#D496FF','#8652D7','#452582','#26163C'],
    pink: ['#FFF4FF','#FF87D0','#D63091','#871664'],
    bronze: ['#FFE1A2','#E69965','#A0523A','#5D2B30'],
    steel: ['#F1FFFF','#A2C9E6','#526C9B','#2F365A'],
    leaf: ['#FFF6A6','#A8E846','#569428','#24513C'],
};
const jewel = 'url(#j)', gold = 'url(#g)', glass = 'url(#v)', silver = 'url(#s)', paper = 'url(#p)';
const art = new Map();

/** Builds an SVG surface with a rounded contour.
 * @param {string} d Path coordinates. @param {string} fill Paint. @param {string} line Stroke.
 * @param {number} w Stroke width. @returns {string} SVG path.
 * Callers: all item compositions in this file, including symbol, flask, gem, scroll and crystal.
 */
function shape(d, fill, line = 'none', w = 2) {
    return `<path d="${d}" fill="${fill}" stroke="${line}" stroke-width="${w}" stroke-linejoin="round" stroke-linecap="round"/>`;
}
/** Places a circular lens or inlay.
 * @param {number} x Horizontal center. @param {number} y Vertical center. @param {number} r Radius.
 * @param {string} fill Paint. @param {string} line Stroke. @param {number} w Stroke width.
 * @returns {string} SVG circle. Callers: gem, flask, seal, crystal and the individual item compositions.
 */
function dot(x, y, r, fill, line = 'none', w = 2) {
    return `<circle cx="${x}" cy="${y}" r="${r}" fill="${fill}" stroke="${line}" stroke-width="${w}"/>`;
}
/** Transforms a group of paths as one piece.
 * @param {string} transform SVG transform. @param {string} content SVG elements.
 * @returns {string} Transformed group. Callers: symbol, flask, scroll and individual item compositions.
 */
function group(transform, content) {
    return `<g transform="${transform}">${content}</g>`;
}
/** Defines a multistop surface finish.
 * @param {string} id Paint key. @param {string[]} colors Ordered color stops.
 * @param {number} x End x as a percentage. @param {number} y End y as a percentage.
 * @returns {string} Gradient. Callers: add.
 */
function gradient(id, colors, x = 30, y = 100) {
    return `<linearGradient id="${id}" x2="${x}%" y2="${y}%">${colors.map((color, i) =>
        `<stop offset="${i / (colors.length - 1)}" stop-color="${color}"/>`).join('')}</linearGradient>`;
}
/** Registers a complete transparent icon with a unique game name.
 * @param {string} name Game item name. @param {string} tone Color family.
 * @param {string} content Layered illustration. @returns {void} Callers: item declarations below.
 */
function add(name, tone, content) {
    if (art.has(name)) throw Error(`Duplicate item: ${name}`);
    const [a,b,c,d] = tones[tone];
    const paints = gradient('j',[a,b,c,d],24,112) + gradient('g',['#FFF5A4','#FFA62E','#FFDF65','#CD601B','#FFF5A8'],100,8)
        + gradient('v',['#E8FFFF','#9BD3FF','#EBFEFF','#6894C8','#42417E'],86,65)
        + gradient('s',['#FBFFFF','#B1D6F5','#FAFFFF','#7587B7','#353A61'],65,82)
        + gradient('p',['#FFE8A4','#FFF9D7','#FFD586','#D17938'],15,107)
        + gradient('prism',['#FFF292','#FF567F','#A24AEA','#279BFF','#74FFF3'],60,84);
    art.set(name, `<svg xmlns="http://www.w3.org/2000/svg" width="120" height="120" viewBox="0 0 48 48"><defs>${paints}</defs>${content}</svg>`);
}

// Large, closed silhouettes keep the inscriptions legible in a 24 dp slot.
const symbols = {
    cross: 'M-3,-9H3V-3H9V3H3V9H-3V3H-9V-3H-3Z',
    drop: 'M0,-11C-2,-6 -8,-1 -8,3C-8,12 8,12 8,3C8,-1 2,-6 0,-11ZM-5,1Q-5,6 0,6Q-6,8 -5,1Z',
    spark: 'M0,-11Q2,-2 10,0Q2,2 0,11Q-2,2 -10,0Q-2,-2 0,-11Z',
    star: 'M0,-10L3,-3L10,-3L5,2L6,9L0,5L-6,9L-5,2L-10,-3L-3,-3Z',
    flame: 'M-1,-11C1,-5 -6,-4 -5,1L-8,-3C-12,6 -5,10 0,10C-5,6 -1,4 1,0Q1,5 5,5L3,10C12,6 9,-4 4,-7L4,-2Q3,-8 -1,-11Z',
    frost: 'M-2,-10H2V-4L7,-7L9,-4L3,0L9,4L7,7L2,4V10H-2V4L-7,7L-9,4L-3,0L-9,-4L-7,-7L-2,-4Z',
    wind: 'M-10,-3Q-6,-11 4,-8Q11,-6 10,1Q8,-5 1,-5L4,-2ZM-10,0L8,-2L4,2L10,3L-8,5L-4,1ZM-7,7L7,5L-2,11L0,7Z',
    bolt: 'M1,-11H9L2,-2H8L-6,11L-3,2H-9Z',
    sun: 'M0,-11L3,-6L8,-8L6,-3L11,0L6,3L8,8L3,6L0,11L-3,6L-8,8L-6,3L-11,0L-6,-3L-8,-8L-3,-6Z',
    moon: 'M3,-10C-13,-10 -13,11 1,10Q8,10 10,3C0,8 -6,-5 3,-10Z',
    leaf: 'M-8,10Q-6,5 -1,1L6,-6L-6,2Q-11,-6 10,-10Q10,8 0,6L-2,5L-6,11Z',
    wing: 'M-9,9Q-8,-6 11,-10L8,-4L1,-1L7,-2L3,3L-3,4L1,5L-4,9Z',
    shield: 'M-9,-7L0,-10L9,-7Q10,4 0,10Q-10,4 -9,-7ZM0,-6V5Q5,1 5,-4Z',
    crown: 'M-10,-7L-4,-2L0,-10L4,-2L10,-7L7,5H-7ZM-7,7H7V10H-7Z',
    spiral: 'M10,1C10,-12 -9,-14 -10,-1C-11,12 7,13 7,2Q6,-5 0,-3Q-5,-1 -1,3Q0,-1 3,1Q3,7 -3,5C-12,0 -1,-13 10,1Z',
    heart: 'M0,10L-8,2C-14,-6 -5,-12 0,-6C5,-12 14,-6 8,2Z',
    eye: 'M-11,0Q0,-15 11,0Q0,15 -11,0ZM-4,0A4,4 0 1,0 4,0A4,4 0 1,0 -4,0Z',
    rune: 'M0,-11L9,0L0,11L-9,0ZM0,-5L-3,0L0,5L3,0Z',
    claw: 'M-10,7L-7,-7L-3,-10L-6,4ZM-4,10L-1,-6L4,-10L1,5ZM3,8L6,-4L10,-7L8,5Z',
    tower: 'M-8,-9H-4V-5H-2V-9H2V-5H4V-9H8V-2L5,1L7,9H-7L-5,1L-8,-2Z',
    crest: 'M-10,-8L-3,-5L0,3L3,-5L10,-8L7,2L0,10L-7,2Z',
    ring: 'M0,-10A10,10 0 1,0 0,10A10,10 0 1,0 0,-10ZM0,-5A5,5 0 1,1 0,5A5,5 0 1,1 0,-5Z',
    book: 'M-10,-7L-2,-5V9L-10,6ZM10,-7L2,-5V9L10,6Z',
};
/** Fits a high-contrast inscription to the center of an item.
 * @param {string} key Symbol name. @param {number} x Center x. @param {number} y Center y.
 * @param {number} size Scale. @param {string} color Fill. @param {string} edge Keyline.
 * @returns {string} SVG group. Callers: gem, flask, seal, crystal and individual item compositions.
 */
function symbol(key, x, y, size, color = ivory, edge = 'none') {
    if (!symbols[key]) throw Error(`Unknown symbol: ${key}`);
    return group(`translate(${x} ${y}) scale(${size})`, shape(symbols[key],color,edge,1.15));
}
/** Draws a faceted cut gem with a polished table.
 * @param {string} tone Gem color. @param {string} sign Resource mark. @returns {string} SVG.
 * Callers: resource gem declarations and Mystic Gem.
 */
function gem(tone, sign) {
    const [a,,c,d] = tones[tone];
    return shape('M7 14L17 5H31L41 14L45 26L24 44L3 26Z',jewel,ink,2.6)
        + shape('M4 26L13 22L24 43Z M41 15L35 22L44 26Z',a)
        + shape('M7 15L18 6L14 21ZM30 6L40 14L33 18Z',ivory)
        + shape('M4 26L7 15L14 21ZM24 43L36 21L44 26Z M17 6H31L24 11Z',c)
        + shape('M14 21L24 11L35 21L24 42Z',d)
        + shape('M9 22L17 11H31L39 22L24 37Z',jewel,d,1.25)
        + shape('M10 21L17 11H31L18 14Z',a) + symbol(sign,24,22,.91,ivory,d)
        + symbol('spark',9,13,.46,ivory) + dot(32,9,1.5,ivory);
}
const cork = shape('M18 4Q24 2 30 4L29 11H19Z','#BD6848',ink,2.1)
    + shape('M19 4H25L24 10H20Z','#FFCA80') + shape('M16 9H32V14H16Z',gold,ink,1.9);
/** Combines a glass silhouette, a meniscus, polished edges and a resource marking.
 * @param {string} type Bottle cut. @param {string} tone Liquid color. @param {string} sign Resource marking.
 * @returns {string} SVG. Callers: recovery items, Last Elixir, and the infusion series.
 */
function flask(type, tone, sign) {
    const [light,,,deep] = tones[tone];
    const [outline,fluid,sheen,y,r] = {
        Draught:['M18 12H30V18L35 22V39Q35 44 30 44H18Q13 44 13 39V22L18 18Z',
            'M16 24Q20 22 24 24T32 24V39Q32 41 29 41H19Q16 41 16 39Z','M16 35V23L20 19',32,.66],
        Potion:['M18 12H30V17C48 23 45 45 24 45S0 23 18 17Z',
            'M10 27Q16 24 24 27T38 26C42 47 6 47 10 27Z','M11 29Q12 23 18 21',33,.79],
        Elixir:['M17 12H31L32 17L42 25L38 36L24 45L10 36L6 25L16 17Z',
            'M10 26L17 21L24 24L31 21L38 26L35 34L24 41L13 34Z','M11 26L18 20',30,.89],
        Infusion:['M18 12H30V19L43 37Q46 44 38 44H10Q2 44 5 37L18 19Z',
            'M8 39L18 24Q23 21 30 24L40 39Q41 41 37 41H11Q7 41 8 39Z','M10 34L18 22',33,.83],
    }[type];
    const ornate = type === 'Elixir';
    const liquid = tone === 'prism' ? 'url(#prism)' : jewel;
    return shape(outline,glass,ink,2.7) + shape(fluid,liquid,deep,1.2)
        + (ornate ? shape('M8 25L12 36L24 44L36 36L40 25L34 33L24 40L14 33Z',gold,brass,1.4)
            + shape('M13 17L16 11L24 15L32 11L35 17L24 22Z',gold,ink,1.6)
            + shape('M18 7L24 2L30 7L24 14Z',liquid,ink,2.2) + dot(22,6,1.6,ivory)
            : cork)
        + (type === 'Infusion' ? shape('M17 15L10 11L8 19L15 18L12 24L18 20L24 17Z',jewel,ink,1.6) : '')
        + shape(sheen,'none',ivory,2.7) + symbol(sign,24,y,r,ivory,deep)
        + dot(ornate?34:type==='Draught'?30:35,ornate?27:36,1.5,light);
}
const resources = [['Health','ruby','cross'],['Mana','blue','drop'],['Spirit','green','spark']];
for (const [key,tone,sign] of resources) {
    add(`${key} Gem`,tone,gem(tone,sign));
    for (const type of ['Draught','Potion','Elixir']) add(`${key} ${type}`,tone,flask(type,tone,sign));
}
add('Mystic Gem','violet',gem('violet','star'));
tones.prism = tones.violet;
add('Last Elixir','prism',shape('M16 13L3 10L6 20L15 24L33 24L42 20L45 10L32 13Z',gold,ink)
    + flask('Elixir','prism','crown') + symbol('spark',38,8,.47,'#FFEC66',brass));
const elements = [['Flames','fire','flame'],['Frost','ice','frost'],['Storms','teal','wind'],['Lightning','violet','bolt'],
    ['Divinity','sun','sun'],['Darkness','night','moon'],['Gaia','leaf','leaf']];
for (const [key,tone,sign] of elements) add(`Infusion of ${key}`,tone,flask('Infusion',tone,sign));
/** Sets an enamel disk in a gold rim.
 * @param {string} sign Center symbol. @param {number} x Center x. @param {number} y Center y.
 * @param {number} radius Outer radius. @returns {string} SVG. Callers: scroll and token declarations.
 */
function seal(sign,x,y,radius) {
    return dot(x,y,radius,gold,ink,1.8) + dot(x,y,radius-2,jewel,brass,1)
        + symbol(sign,x,y,(radius-3)/10,ivory,ink) + dot(x-radius*.55,y-radius*.56,1.5,ivory);
}
/** Rolls parchment around an oversized wax seal with a pair of ribbons.
 * @param {string} sign Spell pictogram. @returns {string} SVG. Callers: scroll declarations.
 */
function scroll(sign) {
    return group('rotate(11 24 24)',shape('M27 6H37Q43 6 42 15H31Z','#B06A43',ink,2.2)
        + shape('M8 33L9 12Q9 6 14 6H37Q32 7 33 13L34 35Q35 41 29 41H10Z',paper,ink,2.4)
        + shape('M12 11H28M12 15H24M12 19H20M12 23H16','none','#B37442',2)
        + shape('M4 33H25Q24 39 29 41H10Q4 41 4 33Z',paper,ink,2.2)
        + shape('M22 27L19 44L25 41L29 45L32 28Z',jewel,ink,1.7))
        + (sign === 'shield' ? shape('M13 14L28 9L43 14Q44 33 28 40Q12 33 13 14Z',gold,ink,2.1)
            + shape('M16 16L28 12L40 16Q40 31 28 37Q16 31 16 16Z',jewel,brass,1.5) + symbol(sign,28,24,.9)
            : sign === 'sun' ? symbol('sun',28,24,1.58,gold,ink) + dot(28,24,9,jewel,brass,1.4) + symbol('spark',28,24,.84)
            : sign === 'spiral' ? shape('M28 7L45 24L28 41L11 24Z',jewel,ink,2) + symbol(sign,28,24,1,ivory)
            : seal(sign,28,24,13.8));
}
const spells = [['Swiftness','teal','wing'],['Protection','blue','shield'],['the Avatar','fire','crown'],
    ['Absorption','violet','spiral'],['Shadows','night','moon'],['Life','ruby','heart'],['the Gods','sun','sun']];
for (const [key,tone,sign] of spells) add(`Scroll of ${key}`,tone,scroll(sign));

add('Caffeinated Candy','ruby',group('rotate(-26 24 24)',
    shape('M12 20L3 14V33L13 28H35L45 34V14L35 20Z',gold,ink,2.3)
    + shape('M4 19L12 23L4 25ZM44 19L36 23L44 26Z','#C36024') + dot(24,24,13,jewel,ink,2.4)
    + shape('M12 22Q23 20 24 12L30 14Q27 24 13 28ZM17 34Q32 28 33 17L36 24Q33 34 24 36Z',ivory)
    + dot(18,17,2.3,ivory)));
add('Energy Drink','teal',group('rotate(12 24 24)',
    shape('M13 5H35L34 9L37 13V38L34 43H14L11 38V13L14 9Z',silver,ink,2.5)
    + shape('M12 13H36V37H12Z','#233555') + shape('M12 13H32L12 31Z M36 18V37H16Z',jewel)
    + shape('M14 5H34V9H14Z',silver,ink,1.6) + shape('M15 15V29','none','#D6FEFF',2)
    + symbol('bolt',24,25,1.3,'#FFF563',ink)));
add('Flower Vase','blue',shape('M23 25Q3 24 4 10Q20 10 23 25Q28 9 44 13Q42 25 23 25Z','#51CA68',ink,2.4)
    + shape('M17 14C7 12 12 3 18 6Q24 -2 30 6C40 4 38 15 32 15Q31 22 24 17Q14 21 17 14Z','#FF6E98',ink,2)
    + dot(24,11,4.2,gold,brass,1.6) + shape('M15 21H33L30 26C40 32 38 44 24 44S8 32 18 26Z',glass,ink,2.5)
    + shape('M13 34L19 31L24 35L29 31L35 34L34 39L29 36L24 40L19 36L14 39Z',jewel)
    + shape('M15 21H33V25H15Z',gold,ink,1.7) + dot(18,31,1.7,ivory));
add('Bubble-Gum','pink',group('rotate(-14 22 29)',shape('M5 16H34L40 22V39H5Z',jewel,ink,2.5)
    + shape('M6 17H34L39 22H6Z',ivory) + shape('M6 24H14L7 37H6ZM20 24H25L17 38H12Z','#FFDEFA')
    + shape('M32 24H39V38H32Z','#99368F')) + dot(31,16,12,jewel,ink,2.4)
    + shape('M24 14Q25 10 30 9','none',ivory,3) + dot(35,34,8,jewel,ink,2) + dot(32,31,2,ivory));

/** Cuts a long crystal with contrasting facets and a broad engraved face.
 * @param {string} tone Crystal color. @param {string} sign Inscription. @param {boolean} cluster Add side spires.
 * @returns {string} SVG. Callers: crystals, shards and fragments.
 */
function crystal(tone, sign, cluster) {
    const [a,,c,d] = tones[tone];
    const spires = shape('M17 40L6 34L3 19L11 22L20 35L35 20L43 14L45 25L32 40Z',jewel,ink,2.3)
        + shape('M4 21L15 35L10 24ZM42 17L37 28L33 30Z',ivory);
    return (cluster ? spires : '') + group(cluster?'rotate(8 24 24)':'rotate(23 24 24)',
        shape('M12 14L25 3L36 15L33 36L23 45L12 35Z',jewel,ink,2.5)
        + shape('M13 15L25 4L20 16L13 34Z',a) + shape('M25 4L35 15L29 17Z',ivory)
        + shape('M24 43L30 16L35 15L32 35Z',c) + shape('M13 34L24 43L19 31ZM24 43L32 35L29 32Z',d)
        + shape('M13 15L20 16L29 16L19 19Z',ivory)) + symbol(sign,24,24,.87,ivory,d);
}
const traits = [['Vigor','ruby','heart'],['Finesse','violet','eye'],['Swiftness','teal','wing'],
    ['Fortitude','green','shield'],['Cunning','sun','spark'],['Knowledge','blue','book']];
const stones = [...traits, elements[0], elements[1], elements[3], ['Tempest','teal','wind'],
    ['Devotion','sun','sun'],['Corruption','night','moon'],['Quintessence','pink','rune']];
for (const [key,tone,sign] of stones) add(`Crystal of ${key}`,tone,crystal(tone,sign,true));
for (const [key,tone,sign] of [['Soul Fragment','teal','spark'],['Shade Fragment','night','eye'],
    ['Crystallized Phazon','blue','bolt'],['Voidseeker Shard','night','moon'],['Featherweight Shard','teal','wing'],
    ['Aether Shard','violet','star'],['Amnesia Shard','pink','spiral']]) add(key,tone,crystal(tone,sign,false));

for (const [key,tone,sign] of [['Token of Blood','ruby','drop'],['Chaos Token','violet','spiral'],['Golden One-Bit Coin','sun','rune']]) {
    add(key,tone,shape('M12 8L33 5L44 15V33L34 43L15 45L4 35V17Z',gold,ink,2.5)
        + shape('M11 31V41M34 30V41M24 30V44','none',brass,1.8) + seal(sign,24,22,18));
}
for (const [key, tone,sign] of [['Golden Lottery Ticket','sun','star'],['Bronze Coupon','bronze','rune'],
    ['Silver Coupon','steel','rune'],['Gold Coupon','sun','rune'],['Platinum Coupon','ice','rune'],
    ['Peerless Voucher','violet','crown'],['Festival Coupon','pink','heart'],['Museum Ticket','teal','tower']]) {
    add(key,tone,group('rotate(-22 24 24)',shape('M4 11H44V20Q37 24 44 28V37H4V28Q11 24 4 20Z',jewel,ink,2.6)
        + shape('M9 15H39M9 33H39M31 15V18M31 22V26M31 30V33','none',ivory,2)
        + symbol(sign,19,24,.93,ivory,ink)));
}
add('Happy Pills','ruby',group('rotate(35 22 24)',shape('M5 15A8 8 0 0 1 21 15V35A8 8 0 0 1 5 35Z',silver,ink,2.5)
    + shape('M5 24V15A8 8 0 0 1 21 15V24Z',jewel,ink,2) + dot(11,13,2.4,ivory))
    + dot(32,29,12,gold,ink,2.4) + dot(28,26,1.6,ink) + dot(36,26,1.6,ink)
    + shape('M27 31Q32 38 37 31','none',brass,2.4));
for (const [key,tone,food] of [
    ['Chow','bronze',dot(14,21,6,'#B86732',ink)+dot(24,16,6,'#EF9950',ink)+dot(32,20,6,'#83402A',ink)],
    ['Edibles','teal',shape('M9 22L6 11L17 15Q23 9 35 13L41 18L35 24Z',silver,ink)+dot(31,17,2,ink)
        + shape('M14 13L8 8M12 12L14 4M14 12L20 7','none','#418A38',3)],
    ['Cuisine','ruby',shape('M7 22Q3 7 22 10L36 16L31 24Z','#C35740',ink)+shape('M14 13L13 18M20 13L19 19','none',brass,2.5)
        + shape('M26 13L34 7Q32 2 38 3L40 6Q48 6 43 12H38L31 18Z',ivory,ink,2)],
]) add(`Monster ${key}`,tone,food + shape('M5 22H43Q42 34 32 38L34 42H14L16 38Q6 34 5 22Z',jewel,ink,2.6)
    + shape('M4 21H44V26H4Z',gold,ink,1.9) + shape('M11 29L15 33','none',ivory,2.4) + symbol('heart',24,32,.48));

// Binding families have a distinct center and paired links. The mount identifies the effect group.
const bindings = [
    ['Slaughter','Balance','Isaac','Destruction','Focus','Friendship'],
    ['Protection','Warding','the Fleet','the Barrier','the Nimble','Negation'],
    ['the Ox','the Raccoon','the Cheetah','the Turtle','the Fox','the Owl'],
    ['the Elementalist','the Heaven-sent','the Demon-fiend','the Curse-weaver','the Earth-walker'],
    ['Surtr','Niflheim','Freyr','Mjolnir','Heimdall','Fenrir'],
    ['Dampening','Stoneskin','Deflection'],
    ['the Fire-eater','the Frost-born','the Wind-waker','the Thunder-child','the Thrice-blessed','the Spirit-ward'],
];
const emblems = [
    [['ruby','claw'],['teal','ring'],['ice','drop'],['fire','flame'],['blue','eye'],['pink','heart']],
    [['blue','shield'],['violet','shield'],['teal','wing'],['steel','tower'],['leaf','wind'],['night','spiral']],
    traits.map(([,tone,sign])=>[tone,sign]),
    [['fire','sun'],['sun','wing'],['night','claw'],['violet','spiral'],['green','leaf']],
    elements.map(([,tone,sign])=>[tone,sign]),
    [['teal','drop'],['bronze','tower'],['steel','shield']],
    elements.map(([,tone,sign])=>[tone,sign]),
];
for (const [family,keys] of bindings.entries()) {
    for (const [i,key] of keys.entries()) {
        const [tone,sign] = emblems[family][i];
        const mount = [1,5,6].includes(family) ? silver : gold;
        const face = [1,5,6].includes(family) ? 'M10 14L24 9L38 14L36 30L24 41L12 30Z'
            : [2,3].includes(family) ? 'M7 24L24 6L41 24L24 42Z' : 'M8 18L17 9H31L40 18V30L31 39H17L8 30Z';
        const links = 'M15 24L6 15Q2 4 14 5L23 14M33 24L42 33Q46 44 34 43L25 34';
        add(`Binding of ${key}`,tone,group([4,6].includes(family)?'rotate(90 24 24)':'rotate(0)',
            shape(links,'none',ink,8) + shape(links,'none',mount,4))
            + shape(face,mount,ink,2.1) + dot(24,24,12.3,jewel,ink,1.7) + symbol(sign,24,24,.99,ivory,ink));
    }
}
const charms = [ ['Featherweight','ice','wing'],['Capacitor','blue','bolt'],['Juggernaut','ruby','shield'],
    ['Butcher','ruby','claw'],['Fatality','fire','crest'],['Overpower','bronze','bolt'],['Swiftness','teal','wing'],
    ['Annihilator','violet','flame'],['Archmage','violet','book'],['Economizer','blue','drop'],['Penetrator','pink','bolt'],
    ['Spellweaver','pink','spiral'],['Voidseeker','night','eye'],['Aether','blue','spark'],['Hollowforged','steel','rune'] ];
for (const [i,element] of ['Fire','Cold','Wind','Lightning','Holy','Dark'].entries()) {
    const [,tone,sign] = elements[i];
    charms.push([`${element} Strike`,tone,sign],[`${element}-proof`,tone,sign]);
}
for (const [key,tone,sign] of charms) {
    for (const grade of ['Lesser','Greater']) {
        const trim = grade === 'Greater' ? gold : silver;
        const body = key.endsWith('-proof') ? 'M8 15L24 10L40 15L38 33L24 45L10 33Z'
            : key.endsWith(' Strike') ? 'M24 8L44 26L24 45L4 26Z' : 'M16 10H32L40 19V34L30 43H18L8 34V19Z';
        add(`${grade} ${key} Charm`,tone,dot(24,9,6,trim,ink,2) + dot(24,9,2.6,ink)
            + shape(body,trim,ink,2.5) + dot(24,26,12.5,jewel,ink,1.6) + symbol(sign,24,26,1,ivory,ink)
            + (grade === 'Greater' ? symbol('spark',39,12,.74,'#FFFA85',brass) : ''));
    }
}

const stock = {
    Cloth: shape('M4 16L29 7L42 13L42 33L16 42L5 36Z',jewel,ink,2.3)
        + shape('M6 17L17 22L41 14M6 26L17 31L41 23M17 22V41','none',ink,1.8)
        + shape('M7 20L15 24M7 29L15 33','none',ivory,2),
    Leather: shape('M4 14L14 5Q24 13 34 5L44 14Q33 23 43 35L33 43Q24 34 15 43L5 35Q15 23 4 14Z',jewel,ink,2.4)
        + shape('M13 15Q24 21 35 15Q29 23 35 34Q24 29 13 34Q19 23 13 15Z','#AB5833','#7B3E29',1.6)
        + shape('M10 14L15 10M18 11L22 13M26 13L31 11','none','#FFDEA3',2),
    Metals: shape('M4 26L24 11L41 15L45 28L24 41L4 37Z',jewel,ink,2.4)
        + shape('M5 26L22 29L40 15L24 12Z',silver) + shape('M24 40L22 29L41 15L44 28Z','#455273',ink,1.6)
        + shape('M10 25L26 14H33L16 26Z',ivory),
    Wood: group('rotate(-30 24 24)',shape('M9 10H40V37H9Z',jewel,ink,2.4)
        + shape('M17 18H40M19 29H40M24 14H33M27 24H36','none',brass,2)
        + shape('M5 16L11 10L17 15V31L11 37L5 31Z',paper,ink,2)
        + shape('M11 17V28','none',brass,2)),
};
for (const [key,body] of Object.entries(stock)) {
    const tone = {Cloth:'violet',Leather:'bronze',Metals:'steel',Wood:'bronze'}[key];
    const scrap = key === 'Metals' ? 'Metal' : key;
    add(`Scrap ${scrap}`,tone,group('translate(-1 4) scale(.75)',body) + group('translate(21 14) rotate(25 10 10) scale(.56)',body));
    for (const [i,grade] of ['Low','Mid','High'].entries()) {
        const trim = ['#E79D63',silver,gold][i];
        const bars = Array.from({length:i+1},(_,n) => shape(`M25 ${38-n*6}l8 3l9 -4v5l-9 4l-8 -3Z`,trim,ink,1.5)).join('');
        add(`${grade}-Grade ${key}`,tone,body + bars);
    }
}
for (const [i,key] of ['Wispy','Diluted','Regular','Robust','Vibrant','Coruscating'].entries()) {
    const tone = ['steel','teal','green','blue','violet','sun'][i];
    add(`${key} Catalyst`,tone,group('rotate(20 24 24)',shape('M15 9H33V35A9 9 0 0 1 15 35Z',glass,ink,2.5)
        + shape(`M18 ${31-i*3}h12V35A6 6 0 0 1 18 35Z`,jewel,ink,1)
        + shape('M13 5H35V12H13Z',gold,ink,2.2) + shape('M20 16V23','none',ivory,2.3))
        + symbol('spark',35,28,.7,tones[tone][0],tones[tone][3]));
}
for (const [key,tone,sign] of [['Weapon','ruby','crest'],['Staff','violet','spark'],['Armor','blue','shield']]) {
    for (const grade of ['Legendary','Peerless']) {
        const trim = grade === 'Legendary' ? gold : 'url(#prism)';
        add(`${grade} ${key} Core`,tone,shape('M24 2L43 13V35L24 46L5 35V13Z',trim,ink,2.3)
            + shape('M24 7L39 16V32L24 41L9 32V16Z',ink)
            + shape('M24 10L36 18V30L24 38L12 30V18Z',jewel) + symbol(sign,24,24,.93,ivory,ink)
            + shape('M5 22H12V26H5ZM36 22H43V26H36Z',trim));
    }
}
add('Soul Stone','teal',shape('M7 30L10 13L25 4L38 12L41 32L27 44L13 39Z',silver,ink,2.5)
    + shape('M12 29L15 16L25 9L34 17L36 31L26 39Z',jewel,ink,1.6) + symbol('spiral',24,24,1));
add('Precursor Artifact','violet',shape('M24 3L40 12L37 36L24 45L11 36L8 12Z',gold,ink,2.5)
    + shape('M24 8L34 16L31 32L24 39L17 32L14 16Z',jewel,ink,2.1) + symbol('spark',24,23,1.13)
    + shape('M4 15L15 20L17 32L8 28ZM44 15L33 20L31 32L40 28Z',gold,ink,2));
add('World Seed','green',shape('M24 23Q26 6 43 6Q43 21 24 23Q4 21 5 7Q21 8 24 23Z',jewel,ink,2.5)
    + shape('M10 29L24 21L38 29L33 39L24 45L15 39Z',gold,ink,2.2) + symbol('leaf',24,32,.8,ink));
add('Energy Cell','green',group('rotate(20 24 24)',shape('M18 3H30V10H18Z',silver,ink)
    + shape('M12 9H36V43H12Z',silver,ink,2.3) + shape('M13 15H35V37H13Z',jewel,ink,1.6)
    + symbol('bolt',24,26,.88,ivory,ink)));
add('Defense Matrix Modulator','blue',shape('M4 9H44V39H4Z',silver,ink,2.3)
    + shape('M9 13H39V35H9Z',jewel,ink,2) + symbol('shield',24,24,1));
add('Repurposed Actuator','steel',shape('M4 18H43V30H4Z',silver,ink,2.5)
    + shape('M10 14H34V34H10Z',jewel,ink,2.3) + shape('M14 14V34M20 14V34M26 14V34','none',ink,2.4));
for (const [key,tone,sign] of [['Silk','violet','spark'],['Kevlar','bronze','shield'],['Mithril','steel','rune'],['Satchel','bronze','star']]) {
    add(key==='Satchel'?key:`${key} Charm Pouch`,tone,shape('M10 6L20 9L27 4L37 7L31 17Q49 38 34 43H14Q-1 38 17 17Z',jewel,ink,2.5)
        + shape('M14 15H34V20H14Z',gold,ink,2) + symbol(sign,24,31,.97,ivory,ink));
}
add('Figurine','pink',shape('M8 36L14 31H34L40 36V43H8Z',gold,ink,2.2)
    + shape('M13 19L9 5L21 11L29 10L37 5L36 20Q42 32 25 34Q6 33 13 19Z',jewel,ink,2.4)
    + dot(19,21,2.6,ink) + dot(30,21,2.6,ink) + shape('M21 26L25 29L28 26Z',ivory));
require('./figurines.cjs')({add, shape, dot, symbol, gradient, group, ink, ivory, gold, jewel, tones});
add('Trophy','sun',shape('M14 12H4Q5 28 18 27M34 12H44Q43 28 30 27','none',ink,5)
    + shape('M14 12H4Q5 28 18 27M34 12H44Q43 28 30 27','none',gold,2.4)
    + shape('M11 6H37Q37 27 27 30V36L35 38V43H13V38L21 36V30Q11 28 11 6Z',gold,ink,2.5)
    + symbol('star',24,17,.76,brass));
add('Gift','ruby',shape('M24 14Q10 0 9 9Q7 17 24 14Q38 0 39 9Q41 17 24 14Z',gold,ink,2)
    + shape('M7 17H41V42H7Z M4 14H44V23H4Z',jewel,ink,2.4) + shape('M20 14H28V42H20Z',gold,ink,1.6));

// Export the Android resources and their compile-time references as a single set.
const lines = ['// Generated by tools/render_items.cjs.', 'package com.mitahv.mobile', '',
    '/** Resource identifiers keyed by original game names, independent of the app language. */',
    'internal val itemSprites = mapOf('];
const seen = new Set();
const pixels = new Map();
for (const [name,svg] of art) {
    const key = 'item_' + name.toLowerCase().replace(/[^a-z0-9]+/g,'_');
    if (seen.has(key)) throw Error(`Duplicate image ID: ${key}`);
    seen.add(key);
    const image = new Resvg(svg,{font:{loadSystemFonts:false}}).render();
    const hash = require('node:crypto').createHash('sha256').update(image.pixels).digest('hex');
    if (pixels.has(hash)) throw Error(`Duplicate images: ${key}, ${pixels.get(hash).key}`);
    pixels.set(hash, {key, png: image.asPng()});
    lines.push(`    "${name}" to R.drawable.${key},`);
}
for (const {key, png} of pixels.values()) fs.writeFileSync(path.join(main,`res/drawable-nodpi/${key}.png`),png);
lines.push(')', '');
fs.writeFileSync(path.join(main,'java/com/mitahv/mobile/ItemSprites.kt'),lines.join('\n'));
console.log(`${seen.size} item illustrations`);
