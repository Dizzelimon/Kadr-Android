/** Run with Node. Exercise the JS in the shipped page using local postMessage events. */
'use strict';
const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const page = fs.readFileSync(__dirname + '/../app/src/main/assets/embed721.html', 'utf8');
const code = page.match(/<script>([\s\S]*?)<\/script>/)[1];
const origin = 'https://rutube.ru';
const config = { kind: 'rt', url: origin + '/play/embed/1234', start: 0 };
const messages = [];
const source = { postMessage(text, target) {
    assert.equal(target, origin);
    messages.push(JSON.parse(text));
} };
const iframe = { contentWindow: source };
const document = {
    createElement(tag) {
        assert.equal(tag, 'iframe');
        return iframe;
    },
    getElementById(id) {
        assert.equal(id, 'video');
        return { replaceWith(node) { assert.equal(node, iframe); } };
    }
};
let receive;
const window = { addEventListener(type, cb) {
    assert.equal(type, 'message');
    receive = cb;
} };
vm.runInNewContext(code.replace('__CONFIG__', JSON.stringify(config)), { window, document, URL });
const status = () => window.kadrReport();
const emit = (event, data) => receive({source, origin, data: {type: 'player:' + event, data}});
const title = 'Во все тяжкие 1 сезон 1 серия';
const options = {title, author:{name:'Реакция на сериал'}, description:'Мой первый просмотр',duration:3486};
const payload = JSON.stringify({type:'player:playOptionsLoaded',data:{playOptions:options}});
receive({source:{},origin,data:payload});
receive({source,origin:origin+'.invalid',data:payload});
receive({source,origin,data:'broken'});
assert.equal(status().title, '');
assert.equal(status().len, 0);
emit('ready');
assert.ok(messages.some(command => command.type === 'player:play'));
receive({source,origin,data:payload});
assert.equal(status().title, title);
assert.equal(status().author, options.author.name);
assert.equal(status().description, options.description);
assert.equal(status().len, 3486);
emit('playOptionLoaded',{title});
assert.equal(status().author, options.author.name);
emit('currentTime',{time:8});
assert.equal(status().t, 8);
emit('adStart');
emit('durationChange',{duration:15});
emit('currentTime',{time:4});
assert.equal(status().len,3486);
assert.equal(status().t,8);
emit('adEnd');
window.kadrCommand('seek', 37);
assert.ok(messages.some(x => x.type === 'player:setCurrentTime' && x.data.time === 37));
emit('playOptionsLoaded',{author:{name:'a'.repeat(100)},description:'b'.repeat(5000),is_paid:true});
assert.equal(status().description.length, 800);
assert.equal(status().author.length, 90);
assert.equal(status().error, true);
console.log('RUTUBE frame origin, title, author, description, duration, player commands and restricted upload passed');

// Independent Kodik window. The page must refuse messages from sibling frames.
{
    const host = 'https://kodikplayer.com';
    const queue = [];
    const player = { postMessage(msg, to) {assert.equal(to, host); queue.push(msg);} };
    const frame = {contentWindow: player};
    let handler;
    const win = {addEventListener(type, f){assert.equal(type,'message');handler=f;}};
    const dom = {createElement(tag){assert.equal(tag,'iframe');return frame;},
        getElementById(){return {replaceWith(node){assert.equal(node,frame);}};}};
    const params = {kind:'kodik',url:host+'/seria/12/aaaaaaaaaaaaaaaa/720p',start:0};
    vm.runInNewContext(code.replace('__CONFIG__', JSON.stringify(params)),{window:win, document:dom,URL});
    const send = (type,value,origin=host,source=player) => handler({origin,source,data:{key:'kodik_player_'+type,value}});
    send('time_update',19,host+'.other');
    send('time_update',42,host,{});
    assert.equal(win.kadrReport().t,0);
    send('duration_update',1460);
    assert.equal(queue[0].value.method,'play');
    assert.equal(win.kadrReport().moved,false);
    send('play');send('time_update',3.5);
    assert.equal(win.kadrReport().t,3.5);
    assert.equal(win.kadrReport().state,'playing');
    win.kadrCommand('seek',101);
    assert.equal(queue.at(-1).value.seconds,101);
    win.kadrCommand('pause',0);send('pause');
    assert.equal(queue.at(-1).value.method,'pause');
    assert.equal(win.kadrReport().state,'paused');
    send('video_ended');assert.equal(win.kadrReport().state,'ended');
    send('error');assert.equal(win.kadrReport().error,true);
    console.log('Kodik simulated events: origin, sender, duration, position, pause, seek, end, error passed');
}
