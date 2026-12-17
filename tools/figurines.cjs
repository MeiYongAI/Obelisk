/** Draw miniature portraits with the item renderer's 48-unit SVG primitives and paints.
 * @param {object} kit Drawing functions, palette and item registration callback.
 * @returns {void} Callers: render_items.cjs.
 */
module.exports = function registerFigurines({add, shape, dot, symbol, gradient, group, ink, ivory, gold, jewel, tones}) {
    const base = shape('M8 40L14 35H34L40 40V44Q24 47 8 44Z',gold,ink,2.3)
        + shape('M10 40Q24 42 38 40','none','#9E4B29',1.5)
        + shape('M13 43H19','none',ivory,1.5);
    const pink = '#FF88AB', white = '#FFFDFF', night = '#343060';
    const hair = 'url(#hair)', coat = 'url(#coat)';
    const backs = {
        straight: 'M26 10Q6 3 6 25L4 36H24Z',
        windswept: 'M27 9Q13 4 3 19L10 17L2 28L9 27L5 37L24 32Z',
        wave: 'M27 10Q9 0 7 19Q7 28 2 28Q5 40 22 36Z',
        curls: 'M25 10Q10 1 7 14Q-2 17 5 26Q-1 35 10 36Q16 42 23 32Z',
        crop: 'M25 10Q10 3 5 22L10 20L5 31L21 28Z',
    };
    const bangs = {
        bob: 'M15 14Q21 1 34 8Q41 10 42 19L19 17L16 24L12 20Z',
        spikes: 'M13 15L18 5L22 9L34 3L32 8L44 9L39 13L45 20L32 16L35 20L21 16L15 22Z',
        sweep: 'M13 15Q20 3 33 8Q41 10 44 20Q30 20 24 14L18 23Z',
        swoop: 'M12 16C21 2 40 5 44 24Q31 22 26 15Q24 28 10 33Z',
        curls: 'M12 17Q7 8 17 8Q21 0 29 6Q38 3 39 11C48 13 43 26 35 19Q29 19 27 15Q23 21 18 19L12 27Z',
        roll: 'M11 17C15 6 36 0 42 13C46 24 31 23 34 15Q28 19 22 15Q19 27 10 29Z',
        crop: 'M13 14Q22 1 39 10L32 11L43 17L28 16L21 20L21 15L15 21Z',
        crest: 'M13 17L9 6L20 9L22 2L30 8L39 6L35 14L23 17L17 23Z',
    };
    const horn = shape('M31 15L38 2L38 16Z',coat,ink,1.8) + shape('M35 10L37 11','none',ivory,1.5);
    const crown = shape('M17 13L16 4L22 8L26 2L29 9L34 6L32 15Z',gold,ink,1.8) + dot(25,10,2,'#E82D85');
    const bow = shape('M13 11Q-1 0 4 16L14 14Q24 21 23 4Q18 3 13 11Z','#FA254D',ink,2)
        + dot(13,12,3,pink,ink,1.4);
    const hat = shape('M6 17L11 7Q13 4 20 7L28 5Q33 5 36 14Z','#C57A39',ink,2)
        + shape('M3 11Q16 19 38 12Q47 11 42 16Q12 26 3 11Z','#FFBD64',ink,2);
    const stripe = 'M22 9Q29 8 32 16L27 16Z';
    const sheen = shape('M22 11Q26 8 31 10','none','#FFFFFF80',2);
    const sparkle = symbol('spark',9,26,.48,ivory);
    const glasses = shape('M17 23L42 18L41 27L35 23Q29 39 22 26Z',night,ink,1.8)
        + shape('M24 24L34 22Q29 34 24 24ZM37 22L41 21L40 25Z','#FA4BC3');
    /** Draw a glossy toy eye with a light reflection and colored iris.
     * @param {number} x Center x. @param {number} y Center y. @param {string} iris Iris paint.
     * @returns {string} SVG layers. Callers: pony, alligator and chicken portraits.
     */
    function eye(x,y,iris) {
        return group(`translate(${x} ${y}) scale(1 1.18)`,dot(0,0,4.7,white,ink,1.35)
            + dot(1,0,3.8,ink) + dot(1.3,1.4,2.35,iris) + dot(1,-.8,2.35,ink) + dot(-.35,-1.7,1.35,white));
    }
    /** Assemble a pony from its silhouette, two-color finishes and optional accessories.
     * @param {string} name English name. @param {string[]} face Coat light and shadow, iris.
     * @param {string[]} mane Back and fringe styles followed by gradient colors.
     * @param {string} detail Foreground artwork. @param {string} trim Back mane decoration.
     * @returns {void} Callers: pony declarations in registerFigurines.
     */
    function pony(name, [light,shadow,iris], [back,fringe,...colors], detail = '', trim = '') {
        if (!backs[back] || !bangs[fringe]) throw Error(`Missing mane for ${name}`);
        const paints = gradient('coat',[light,light,shadow],20,100) + gradient('hair',colors,30,95);
        add(`${name} Figurine`, 'sun', `<defs>${paints}</defs>` + base
            + shape(backs[back],hair,ink,2.2) + trim
            + shape('M14 37L18 24Q14 9 29 11Q39 11 39 24L44 26Q45 36 34 35L27 34L27 38Z',coat,ink,2.2)
            + shape('M31 30Q38 26 43 27Q43 34 35 34Z','#FFFFFF55')
            + shape('M33 31Q35 34 40 32','none',ink,1.4) + dot(40,28,1,ink)
            + dot(22,30,2.4,'#ED588755') + eye(30,24.5,iris)
            + shape(bangs[fringe],hair,ink,2.1) + sheen
            + shape('M20 17Q17 8 10 7Q9 18 16 21',coat,ink,2.1)
            + shape('M13 11Q14 17 17 17Z',shadow) + detail);
    }
    const violet = '#9851ED', blue = '#269FEF', green = '#22C979', red = '#FF4175';
    pony('Twilight Sparkle',['#D7A5FF','#9651CD',violet],['straight','bob',night,'#522681'],
        shape(stripe,'#FF319C') + horn,shape('M9 20L13 21L10 35H7Z','#F02D91') + sparkle);
    pony('Rainbow Dash',['#89E9FF','#359DDC',red],['windswept','spikes','#FF354F','#FF821F','#FFE043'],
        shape('M25 10L32 6L29 10L39 10L34 13Z','#FF303B'),
        shape('M5 26L12 19L16 22L8 25Z','#6FFF69') + shape('M8 34L12 25L16 24L14 30Z',blue)
        + shape('M8 34L16 29L15 33Z',violet));
    pony('Applejack',['#FFD078','#F78735',green],['wave','sweep','#FFFFBD','#F5B532'],
        hat + dot(21,27,1,ivory) + dot(24,30,1,ivory) + dot(20,31,1,ivory),shape('M5 28L13 31','none',red,3));
    pony('Fluttershy',['#FFF5A0','#EDB54A','#16C9BA'],['wave','swoop','#FFD5E3','#F968AE'],
        shape('M18 22L14 28','none','#FFDEEB',2));
    pony('Pinkie Pie',['#FFB3D6','#F44F91',blue],['curls','curls','#FF5AAA','#DA0864'],
        shape('M36 15Q39 13 40 16','none',pink,1.8),dot(8,21,2,pink));
    pony('Rarity',[white,'#CABDEB',blue],['curls','roll','#9553DF','#362477'],horn,
        shape('M12 26C1 25 6 37 10 31','none','#D59CFF',2));
    pony('Trixie',['#84DDFF','#447DC8',violet],['wave','sweep',white,'#97C9F9'],
        shape('M8 17L17 3Q27 3 32 9L23 8L32 16Z','#7750CC',ink,2) + symbol('star',18,11,.4,gold)
        + shape('M4 17L35 14Q26 20 8 20Z','#B595FF',ink,1.7));
    pony('Princess Celestia',[white,'#FFC6DD',violet],['wave','swoop','#66C9FF','#7CFFD2','#CCA2FF',pink],crown + horn,
        shape('M4 29Q10 30 13 19L16 24Q11 36 4 29Z','#63FFE1') + sparkle);
    pony('Princess Luna',['#666BC4','#353371','#27EDFF'],['wave','sweep','#6353EB','#242478'],
        crown + horn,symbol('moon',9,30,.46,ivory));
    pony('Apple Bloom',['#FFF69A','#F4A737',red],['wave','sweep','#FF545B','#BC1744'],bow);
    pony('Scootaloo',['#FFB454','#FB6F38',violet],['crop','spikes','#FD51AE','#922489']);
    pony('Sweetie Belle',[white,'#C4B6E9',green],['curls','roll',pink,'#FEC7F2','#A758DD'],horn);
    pony('Big Macintosh',['#FF6356','#AF283A',green],['crop','crop','#FFD04F','#EC631A'],
        shape('M12 31L28 37L25 40L10 36Z',gold,ink,1.7));
    pony('Spitfire',['#FFE05B','#FA932E','#E58D30'],['windswept','crest','#FF3D28','#FF9420','#FFE132'],
        shape('M14 14L35 9L34 16L17 19Z',night,ink,1.5) + dot(26,14,4.5,blue,gold,2));
    pony('Derpy Hooves',['#CCD7E3','#8291AE','#FFB626'],['windswept','crop','#FFFCC5','#F5C34E'],
        '',dot(10,23,2,white) + dot(11,30,1.5,white));
    pony('Lyra Heartstrings',['#9BFFDB','#35BCAB','#FF9C18'],['wave','crop','#1BD6CE',white,'#44C7D6'],horn);
    pony('Octavia',['#CAC4D8','#807891',violet],['straight','swoop','#555568','#18162C'],
        group('translate(6 28) scale(.66)',bow));
    pony('Zecora',['#E8ECF3','#9699AB','#16CABC'],['crop','crest',ink,white,ink,white,ink],
        shape('M18 22L24 24L18 25ZM18 27L25 29L17 31ZM38 21L35 23L38 26Z',ink)
        + dot(13,20,3,'none',gold,2) + shape('M16 33L26 36M14 36L24 39','none',gold,2));
    pony('Cheerilee',['#DC629F','#9F295F',green],['wave','roll','#FF9EC4','#FFE2F1','#F16DAB'],
        '',symbol('sun',10,29,.48,ivory) + dot(10,29,2,gold));
    pony('Vinyl Scratch',['#FFFDE7','#E2D6BD',red],['windswept','spikes','#00F4FF','#214CEC','#231AA0'],horn + glasses);
    pony('Daring Do',['#FFE58B','#BE872F',red],['windswept','sweep',white,'#414050'],
        shape('M7 17Q11 3 23 5Q35 5 38 14Z','#E7D38A',ink,2) + shape('M23 6L24 16','none','#96723E',1.8)
        + shape('M4 17L43 13L43 17L5 21Z','#AC935A',ink,2));
    pony('Doctor Whooves',['#DFAB75','#99552D',blue],['crop','crest','#965032','#482734'],
        group('translate(6 28) scale(.66)',bow));
    pony('Berry Punch',['#E89AD8','#B85193','#D03975'],['curls','swoop','#C73980','#661B59'],
        '',dot(7,26,2.6,violet,ink,1) + dot(12,26,2.6,violet,ink,1) + dot(10,30,2.6,violet,ink,1));
    pony('Bon-Bon',['#FFF4C7','#E1B479',blue],['curls','roll',night,night,pink,pink],
        shape('M18 10Q30 4 39 12Q30 8 27 16Z',night),shape('M6 23Q12 27 11 34Q14 31 16 24Z',night));
    pony('Fluffle Puff',['#FFC1DB','#EC79B0',blue],['curls','curls','#FFF0F7','#FF98C6'],
        shape('M13 22Q7 19 6 26Q1 33 9 35Q13 42 19 36Q28 41 29 33Q27 27 22 29Q20 21 13 22Z','#FFC3DE',ink,1.8)
        + shape('M34 32Q35 40 39 33Z',red,ink,1.2));

    add('Angel Bunny Figurine','pink',base
        + shape('M15 19C3 1 16 -5 21 16H26C28 -6 43 2 33 19C47 40 2 44 15 19Z',white,ink,2.3)
        + shape('M17 17L13 7L19 16ZM28 16L34 7L31 17Z',pink)
        + dot(18,25,2.5,ink) + dot(30,25,2.5,ink) + shape('M15 21L21 23M27 23L33 21','none',ink,1.9)
        + shape('M21 28H27L24 31Z',red) + shape('M20 32Q23 33 24 30Q25 33 28 32','none',ink,1.4));
    add('Gummy Figurine','green',base
        + shape('M8 34L4 22L9 23L7 15L13 17Q17 1 24 13Q36 1 36 21Q47 20 44 30Q43 39 17 37Z',jewel,ink,2.3)
        + eye(19,18,violet) + eye(30,16,violet)
        + shape('M13 29Q26 33 44 29Q43 37 22 37Q16 36 13 29Z','#DFFF88',ink,1.8)
        + dot(34,26,1.2,ink) + dot(39,25,1.2,ink));
    for (const [color,tone] of Object.entries({Red:'ruby', Orange:'fire', Yellow:'sun', Green:'green', Blue:'blue', Indigo:'night', Violet:'violet'})) {
        add(`${color} Chicken Figurine`,tone,base
            + shape('M17 17Q6 7 18 8Q22 -2 27 8Q39 4 33 17Z','#FF4851',ink,2.1)
            + shape('M11 23C10 8 40 6 39 24Q45 40 18 37Q7 36 4 20Z',jewel,ink,2.3)
            + shape('M19 24Q23 37 9 29Z',tones[tone][0],ink,1.7) + eye(29,21,'#884421')
            + shape('M33 26L39 22L45 26L37 30Z',gold,ink,1.8));
    }
};
