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
]);
