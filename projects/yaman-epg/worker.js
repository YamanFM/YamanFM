// Yaman FM - EPG proxy worker (bein sports guide). Cache 10 min.
const UA = 'Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36';

function beinUrl(lang, date) {
  const ar = lang === 'ar';
  return 'https://www.bein.com/' + (ar ? 'ar' : 'en') + '/epg-ajax-template/?action=epg_fetch&category=sports&serviceidentity=bein.net'
    + '&offset=0&mins=00&cdate=' + encodeURIComponent(date) + '&language=' + (ar ? 'AR' : 'EN')
    + '&postid=' + (ar ? '25344' : '25356') + '&loadindex=0';
}

export default {
  async fetch(req, env, ctx) {
    const u = new URL(req.url);
    if (u.pathname === '/' || u.pathname === '/health') {
      return new Response(JSON.stringify({ ok: true, worker: 'yaman-epg' }), { headers: { 'content-type': 'application/json; charset=utf-8', 'access-control-allow-origin': '*' } });
    }
    const lang = (u.searchParams.get('lang') || 'ar').toLowerCase() === 'en' ? 'en' : 'ar';
    const date = u.searchParams.get('date') || new Date().toISOString().slice(0, 10);
    const cache = caches.default;
    const key = new Request('https://yaman-epg/cache/' + lang + '/' + date, { method: 'GET' });
    let hit = await cache.match(key);
    if (hit) return hit;
    try {
      const r = await fetch(beinUrl(lang, date), { headers: { 'user-agent': UA, 'accept': 'text/html,application/xhtml+xml,*/*', 'referer': 'https://www.bein.com/' } });
      const body = await r.text();
      const out = new Response(body, { status: r.ok ? 200 : 502, headers: { 'content-type': 'text/html; charset=utf-8', 'access-control-allow-origin': '*', 'cache-control': 'public, max-age=600' } });
      if (r.ok && body.length > 200) ctx.waitUntil(cache.put(key, out.clone()));
      return out;
    } catch (e) {
      return new Response(JSON.stringify({ ok: false, error: String(e) }), { status: 502, headers: { 'content-type': 'application/json; charset=utf-8', 'access-control-allow-origin': '*' } });
    }
  }
};
