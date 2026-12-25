/* Generated from the controllers of this service: every endpoint, with its access rule and a sample request. */
const ENDPOINTS = [{"m":"POST","p":"/api/v1/ai/campaign-coach","g":"Ai","d":"","a":"signed in","b":{"text":"Hello from Postman"},"q":[],"f":[]},{"m":"POST","p":"/api/v1/ai/chat","g":"Ai","d":"A conversation.","a":"signed in","b":{"messages":[{"role":"string","content":"Hello from Postman"}]},"q":[],"f":[]},{"m":"POST","p":"/api/v1/ai/scam-check","g":"Ai","d":"","a":"signed in","b":{"text":"Hello from Postman"},"q":[],"f":[]},{"m":"GET","p":"/api/v1/ai/status","g":"Ai","d":"Lets the app say whether the assistant is switched on, without showing anything about the key.","a":"signed in","b":null,"q":[],"f":[]},{"m":"POST","p":"/api/v1/ai/translate","g":"Ai","d":"","a":"signed in","b":{"text":"Hello from Postman","language":"string"},"q":[],"f":[]},{"m":"GET","p":"/health","g":"Health","d":"","a":"public","b":null,"q":[],"f":[]},{"m":"GET","p":"/api/v1/privacy/export","g":"Privacy","d":"","a":"signed in","b":null,"q":[],"f":[]}];
const tool = (title, sub, path, fields, button) => ({title, sub, render: () => {
  const out = h('div', {});
  return [form(title, fields, button, async v => {
    out.replaceChildren(empty('Thinking...'));
    try { const r = await api('ai', 'POST', '/api/v1/ai/' + path, v); out.replaceChildren(h('div', {class: 'card'}, h('h3', {}, 'Answer'), h('p', {class: 'text'}, r.answer))); }
    catch (e) { out.replaceChildren(empty(e.message)); }
  }), out];
}});
boot('ai', [
  tool('Campaign coach', 'Improve a draft campaign. Needs AI_API_KEY in .env.', 'campaign-coach', [{name: 'text', label: 'Your draft', type: 'textarea'}], 'Coach me'),
  tool('Translate', 'Translate a post or campaign.', 'translate', [{name: 'language', label: 'Language', value: 'Kiswahili'}, {name: 'text', label: 'Text', type: 'textarea'}], 'Translate'),
  tool('Scam check', 'Screen text for warning signs. Advice only.', 'scam-check', [{name: 'text', label: 'Text to check', type: 'textarea'}], 'Check'),
  {title: 'Chat', sub: 'A conversation with the assistant. Earlier messages are sent each time; nothing is kept on the server.', render: async () => {
    const turns = [], log = h('div', {class: 'chat'});
    const draw = () => log.replaceChildren(...turns.map(t => h('div', {class: 'bubble' + (t.role === 'user' ? ' me' : '')}, t.content)));
    const f = form('Message', [{name: 'content', label: 'Say something', type: 'textarea'}], 'Send', async v => {
      if (!v.content.trim()) return;
      turns.push({role: 'user', content: v.content}); draw(); f.reset();
      try { const r = await api('ai', 'POST', '/api/v1/ai/chat', {messages: turns}); turns.push({role: 'assistant', content: r.reply || r.text || r.answer || JSON.stringify(r)}); }
      catch (e) { turns.pop(); draw(); throw e; }
      draw();
    });
    withEmoji(f, 'content');
    return [log, f];
  }},
  {title: 'Status', sub: 'Whether the assistant is switched on. The key itself is never shown.', render: async () => {
    const r = await api('ai', 'GET', '/api/v1/ai/status');
    return h('div', {class: 'card'}, h('span', {class: 'pill'}, r.ready ? 'Ready' : 'Not set up'),
      h('p', {class: 'text'}, r.ready ? 'The assistant has an API key and will answer.' : 'Add AI_API_KEY to the AI service .env file, as its README describes, and restart the service.'));
  }},
  explorerTab('ai', ENDPOINTS),
]);
