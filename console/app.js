/* Generated from the controllers of this service: every endpoint, with its access rule and a sample request. */
const ENDPOINTS = [{"m":"POST","p":"/api/v1/ai/campaign-coach","g":"Ai","d":"","a":"signed in","b":{"text":"Hello from Postman"},"q":[],"f":[]},{"m":"POST","p":"/api/v1/ai/chat","g":"Ai","d":"A conversation.","a":"signed in","b":{"messages":[{"role":"string","content":"Hello from Postman"}]},"q":[],"f":[]},{"m":"POST","p":"/api/v1/ai/scam-check","g":"Ai","d":"","a":"signed in","b":{"text":"Hello from Postman"},"q":[],"f":[]},{"m":"GET","p":"/api/v1/ai/status","g":"Ai","d":"Lets the app say whether the assistant is switched on, without showing anything about the key.","a":"signed in","b":null,"q":[],"f":[]},{"m":"POST","p":"/api/v1/ai/translate","g":"Ai","d":"","a":"signed in","b":{"text":"Hello from Postman","language":"string"},"q":[],"f":[]},{"m":"GET","p":"/health","g":"Health","d":"","a":"public","b":null,"q":[],"f":[]},{"m":"GET","p":"/api/v1/privacy/export","g":"Privacy","d":"","a":"signed in","b":null,"q":[],"f":[]}];
/* Brightforth AI as the app has it: a header, starter ideas, bubbles with light formatting, and a box to write in. */
const AI_IDEAS = [
  ['How do I start a funding campaign?', 'How do I start a funding campaign on Brightforth?', true],
  ['Help me write my campaign story', 'Help me write the story for my campaign. Ask me what you need to know first.', true],
  ['How does my wallet work?', 'How does my Brightforth wallet work? How do I add money and send it?', true],
  ['Is this message a scam?', 'Is this message a scam? ', false],
  ['Translate this', 'Translate this into Swahili: ', false]];
const AI_KEPT = {turns: [], who: null};

/** Plain text with **bold**, headings and dash lists turned into something readable. */
function aiText(text) {
  const inline = line => line.split(/(\*\*[^*]+\*\*)/).filter(Boolean).map(p => p.startsWith('**') && p.endsWith('**') ? h('b', {}, p.slice(2, -2)) : p);
  const out = []; let list = null;
  for (const raw of String(text || '').split('\n')) {
    const line = raw.trimEnd();
    const bullet = line.match(/^\s*[-*]\s+(.*)/) || line.match(/^\s*\d+[.)]\s+(.*)/);
    if (bullet) { if (!list) { list = h('ul', {}); out.push(list); } list.append(h('li', {}, ...inline(bullet[1]))); continue; }
    list = null;
    if (!line.trim()) continue;
    const head = line.match(/^#{1,4}\s+(.*)/);
    out.push(head ? h('p', {class: 'aihead'}, ...inline(head[1])) : h('p', {}, ...inline(line)));
  }
  return out;
}

async function aiAssistant() {
  if (AI_KEPT.who !== store.user.id) { AI_KEPT.turns = []; AI_KEPT.who = store.user.id; }
  const turns = AI_KEPT.turns;
  const log = h('div', {class: 'ailog'});
  const input = h('textarea', {rows: 1, placeholder: 'Ask Brightforth AI', onkeydown: ev => { if (ev.key === 'Enter' && !ev.shiftKey) { ev.preventDefault(); attempt(() => send(input.value)); } }});
  let waiting = false;
  const draw = () => {
    if (!turns.length && !waiting) {
      put(log, h('div', {class: 'aiempty'}, h('h2', {}, 'How can I help?'),
        h('p', {class: 'muted'}, 'I can explain how Brightforth works, help you write a campaign, check a message for scam signs and translate.'),
        h('div', {class: 'row center'}, AI_IDEAS.map(([label, text, go]) => h('button', {class: 'cpill', type: 'button', onclick: () => attempt(async () => { if (go) await send(text); else { input.value = text; input.focus(); } })}, label)))));
      return;
    }
    put(log, [...turns.map(t => h('div', {class: 'aimsg' + (t.role === 'user' ? ' me' : '')}, h('div', {class: 'aibubble'}, t.role === 'user' ? h('p', {}, t.content) : aiText(t.content)))),
      waiting ? h('div', {class: 'aimsg'}, h('div', {class: 'aibubble muted'}, 'Thinking')) : null]);
    log.scrollTop = log.scrollHeight;
  };
  async function send(text) {
    text = String(text || '').trim();
    if (!text || waiting) return;
    turns.push({role: 'user', content: text}); input.value = ''; waiting = true; draw();
    try {
      const r = await api('ai', 'POST', '/api/v1/ai/chat', {messages: turns});
      turns.push({role: 'assistant', content: r.reply || r.text || r.answer || JSON.stringify(r)});
    } catch (e) { turns.pop(); input.value = text; throw e; }
    finally { waiting = false; draw(); }
  }
  const head = h('div', {class: 'aihead2'}, h('div', {}, h('b', {}, 'Brightforth AI'), h('div', {class: 'muted'}, 'Ask about funding, your wallet, writing or scams')),
    btn('New chat', async () => { turns.length = 0; draw(); }, 'alt tiny'));
  const box = h('div', {class: 'aibox'}, h('div', {class: 'mcompose'}, input, btn('Send', () => send(input.value))));
  draw();
  return [h('div', {class: 'aipane'}, head, log, box)];
}

const tool = (title, sub, path, fields, button) => ({title, sub, render: () => {
  const out = h('div', {});
  return [form(title, fields, button, async v => {
    out.replaceChildren(empty('Thinking...'));
    try { const r = await api('ai', 'POST', '/api/v1/ai/' + path, v); out.replaceChildren(h('div', {class: 'card'}, h('h3', {}, 'Answer'), h('p', {class: 'text'}, r.answer))); }
    catch (e) { out.replaceChildren(empty(e.message)); }
  }), out];
}});
boot('ai', [
  {title: 'Assistant', sub: 'Ask about funding, your wallet, writing or scams. Earlier messages are sent each time; nothing is kept on the server.', render: aiAssistant},
  tool('Campaign coach', 'Improve a draft campaign. Needs AI_API_KEY in .env.', 'campaign-coach', [{name: 'text', label: 'Your draft', type: 'textarea'}], 'Coach me'),
  tool('Translate', 'Translate a post or campaign.', 'translate', [{name: 'language', label: 'Language', value: 'Kiswahili'}, {name: 'text', label: 'Text', type: 'textarea'}], 'Translate'),
  tool('Scam check', 'Screen text for warning signs. Advice only.', 'scam-check', [{name: 'text', label: 'Text to check', type: 'textarea'}], 'Check'),
  {title: 'Status', sub: 'Whether the assistant is switched on. The key itself is never shown.', render: async () => {
    const r = await api('ai', 'GET', '/api/v1/ai/status');
    return h('div', {class: 'card'}, h('span', {class: 'pill'}, r.ready ? 'Ready' : 'Not set up'),
      h('p', {class: 'text'}, r.ready ? 'The assistant has an API key and will answer.' : 'Add AI_API_KEY to the AI service .env file, as its README describes, and restart the service.'));
  }},
  explorerTab('ai', ENDPOINTS),
]);
