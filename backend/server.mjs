import http from 'node:http';
import { timingSafeEqual } from 'node:crypto';

const port = Number(process.env.PORT || 8787);
const host = process.env.HOST || '127.0.0.1';
const apiKey = process.env.OPENAI_API_KEY;
const appToken = process.env.LUMA_ACCESS_TOKEN;
const model = process.env.OPENAI_MODEL || 'gpt-4.1-mini';
const requestsByAddress = new Map();

if (!appToken) {
  console.error('Set LUMA_ACCESS_TOKEN before starting the server.');
  process.exit(1);
}
if (appToken.length < 32) {
  console.error('LUMA_ACCESS_TOKEN must be at least 32 characters.');
  process.exit(1);
}

const server = http.createServer(async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Cache-Control', 'no-store');
  const supplied = (req.headers.authorization || '').replace(/^Bearer\s+/i, '');
  const a = Buffer.from(supplied);
  const b = Buffer.from(appToken);
  const authorized = a.length === b.length && timingSafeEqual(a, b);
  if (!authorized) return send(res, 401, { error: 'Backend access token is invalid.' });

  const address = req.socket.remoteAddress || 'unknown';
  const now = Date.now();
  const recent = (requestsByAddress.get(address) || []).filter(time => now - time < 60_000);
  if (recent.length >= 20) return send(res, 429, { error: 'Too many requests. Please wait a minute and try again.' });
  recent.push(now);
  requestsByAddress.set(address, recent);

  if (req.method === 'POST' && req.url === '/api/health') {
    return send(res, 200, { ready: Boolean(apiKey), model });
  }
  if (req.method !== 'POST' || req.url !== '/api/ask') return send(res, 404, { error: 'Not found.' });
  if (!apiKey) return send(res, 503, { error: 'OPENAI_API_KEY is not configured on the backend.' });

  try {
    const body = await readJson(req);
    const question = typeof body.question === 'string' ? body.question.trim() : '';
    const language = body.language === 'hi' ? 'hi' : 'en';
    if (!question || question.length > 2000) return send(res, 400, { error: 'Question must contain 1 to 2000 characters.' });
    const instructions = language === 'hi'
      ? 'You are Kuku, a kind and clear Hindi-speaking mobile assistant. Answer in natural Hindi using Devanagari. Keep answers concise and helpful. Do not claim to have performed actions on the phone.'
      : 'You are Kuku, a kind and clear mobile assistant. Answer in concise, helpful English. Do not claim to have performed actions on the phone.';
    const upstream = await fetch('https://api.openai.com/v1/responses', {
      method: 'POST',
      headers: { Authorization: `Bearer ${apiKey}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ model, instructions, input: question, max_output_tokens: 450, store: false }),
      signal: AbortSignal.timeout(30000),
    });
    const data = await upstream.json().catch(() => ({}));
    if (!upstream.ok) {
      const message = data?.error?.message || `OpenAI request failed (HTTP ${upstream.status}).`;
      return send(res, upstream.status === 429 ? 429 : 502, { error: message });
    }
    const answer = (data.output || []).flatMap(item => item.type === 'message' ? item.content || [] : [])
      .filter(part => part.type === 'output_text').map(part => part.text).join('\n').trim();
    if (!answer) return send(res, 502, { error: 'The AI service did not return a text answer.' });
    return send(res, 200, { answer });
  } catch (error) {
    const message = error?.name === 'TimeoutError' ? 'The AI request timed out. Please try again.' : error.message || 'Request failed.';
    return send(res, 400, { error: message });
  }
});

server.listen(port, host, () => console.log(`Luma AI backend listening on http://${host}:${port}`));

function send(res, status, body) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify(body));
}

async function readJson(req) {
  let raw = '';
  for await (const chunk of req) {
    raw += chunk;
    if (raw.length > 12000) throw new Error('Request body is too large.');
  }
  return JSON.parse(raw || '{}');
}
