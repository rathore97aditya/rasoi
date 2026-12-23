// Stands in for Zepto in tests: the sign-in (OAuth with PKCE) and a few read tools of its MCP server.
// Answer layouts here are made up; the real ones are learned from the connection report.
const http = require('http'), crypto = require('crypto');
const base = 'http://127.0.0.1:8766';
let codes = {}, called = [];
const tools = [
  { name: 'list_order_history', inputSchema: { type: 'object', properties: { page: { type: 'integer' }, limit: { type: 'integer' } } } },
  { name: 'get_order_detail', inputSchema: { type: 'object', properties: { orderId: { type: 'string' } }, required: ['orderId'] } },
  { name: 'get_past_order_items', inputSchema: { type: 'object', properties: {} } },
  { name: 'search_products', inputSchema: { type: 'object', properties: { query: { type: 'string' } }, required: ['query'] } },
  { name: 'list_saved_addresses', inputSchema: { type: 'object', properties: {} } },
  { name: 'view_cart', inputSchema: { type: 'object', properties: {} } },
  { name: 'create_order', inputSchema: { type: 'object', properties: { confirmOrder: { type: 'boolean' } } } },
];
// Laid out as Zepto really answers; every name and number is made up.
const items = [
  { productName: 'Amul Taaza Toned Milk', packsize: '1 pack (500 ml)', quantityOrdered: 2, quantityFulfilled: 2, unitSellingPrice: 2900 },
  { productName: 'Fresh Onion', packsize: '1 kg', quantityOrdered: 1, quantityFulfilled: 1 },
  { productName: 'Aashirvaad Atta', packsize: '5 kg', quantityOrdered: 1, quantityFulfilled: 1 },
  { productName: 'Handling Fee', quantityOrdered: 1, quantityFulfilled: 1 },
  { productName: 'Green Peas', packsize: '500 g', quantityOrdered: 1, quantityFulfilled: 0 },
];
const orders = [
  { id: 'o-1', code: 'AAA111', formattedStatus: 'DELIVERED', itemQuantityCount: 5, grandTotalAmount: 41200,
    productsNamesAndCounts: [{ name: 'Amul Taaza Toned Milk | Pouch', count: 2 }, { name: 'Fresh Onion', count: 1 },
      { name: 'Aashirvaad Atta', count: 1 }] },
  { id: 'o-2', code: 'BBB222', formattedStatus: 'DELIVERED', itemQuantityCount: 2, grandTotalAmount: 9900,
    productsNamesAndCounts: [{ name: 'Fresh Tomato', count: 2 }] },
];
function answer(name, args) {
  if (name === 'list_order_history') return { content: [{ type: 'text', text: JSON.stringify({ orders, count: 2 }) }], structuredContent: { orders, count: 2 } };
  if (name === 'get_order_detail') {
    if (args.orderId !== 'o-1') return { isError: true, content: [{ type: 'text', text: 'No such order' }] };
    return { content: [{ type: 'text', text: 'Order detail' }], structuredContent: { orderId: 'o-1', id: 'o-1', code: 'AAA111', placedTime: '2026-12-20T08:00:00Z', userPhone: '9000000001', userAddressFormatted: 'Flat 9, Made Up Tower, Gurugram 122001', shipments: [{ status: 'DELIVERED', products: items }], billSummary: { itemTotal: 30200 } } };
  }
  if (name === 'list_saved_addresses') return { content: [{ type: 'text', text: 'Home: Flat 9, Made Up Tower, Gurugram 122001\nAddressId: abc-123' }] };
  if (name === 'search_products') return { content: [{ type: 'text', text: '1. Amul Gold Milk 1 L - ₹72 (id: p-1)' }] };
  return { content: [{ type: 'text', text: 'Nothing here' }] };
}
function body(req) { return new Promise(r => { let s = ''; req.on('data', d => s += d); req.on('end', () => r(s)); }); }
function json(res, code, value, headers) { res.writeHead(code, Object.assign({ 'Content-Type': 'application/json' }, headers || {})); res.end(JSON.stringify(value)); }
http.createServer(async (req, res) => {
  const url = new URL(req.url, base), text = await body(req);
  if (url.pathname === '/.well-known/oauth-protected-resource/mcp') return json(res, 200, { authorization_servers: [base], scopes_supported: ['tools:read'] });
  if (url.pathname === '/.well-known/oauth-authorization-server') return json(res, 200, { authorization_endpoint: base + '/authorize', token_endpoint: base + '/token', registration_endpoint: base + '/register' });
  if (url.pathname === '/register') {
    // As reported of the real shop: a request holding the loopback number is turned away by a firewall.
    if (text.includes('127.0.0.1')) { res.writeHead(403, { 'Content-Type': 'text/html' }); return res.end('<h1>403 Forbidden</h1>'); }
    return json(res, 201, { client_id: 'client-1' });
  }
  if (url.pathname === '/authorize') {
    const q = url.searchParams, code = crypto.randomUUID();
    codes[code] = q.get('code_challenge');
    const back = q.get('redirect_uri') + '?code=' + code + '&state=' + q.get('state');
    if (process.env.PAGE) {
      // For pictures: a page to tap, as a person would after typing an OTP.
      res.writeHead(200, { 'Content-Type': 'text/html' });
      return res.end('<meta name=viewport content="width=device-width"><body style="font:28px sans-serif;text-align:center;padding:60px">Made-up shop<p><a href="' + back + '">Finish signing in</a></p>');
    }
    res.writeHead(302, { Location: back });
    return res.end();
  }
  if (url.pathname === '/token') {
    const f = new URLSearchParams(text);
    if (f.get('grant_type') === 'refresh_token') return f.get('refresh_token') === 'r-1' ? json(res, 200, { access_token: 't-2', expires_in: 3600 }) : json(res, 400, {});
    const want = codes[f.get('code')];
    const got = crypto.createHash('sha256').update(f.get('code_verifier') || '').digest('base64url');
    delete codes[f.get('code')];
    return want && want === got ? json(res, 200, { access_token: 't-1', refresh_token: 'r-1', expires_in: 3600 }) : json(res, 400, {});
  }
  if (url.pathname === '/called') return json(res, 200, called);
  if (url.pathname === '/mcp') {
    if (!/^Bearer t-/.test(req.headers.authorization || '')) return json(res, 401, {});
    const m = JSON.parse(text);
    if (m.method === 'initialize') return json(res, 200, { jsonrpc: '2.0', id: m.id, result: { protocolVersion: '2025-06-18' } }, { 'Mcp-Session-Id': 's-1' });
    if (req.headers['mcp-session-id'] !== 's-1') return json(res, 404, {});
    if (m.method === 'notifications/initialized') { res.writeHead(202); return res.end(); }
    let result;
    if (m.method === 'tools/list') result = { tools };
    else { called.push(m.params.name); result = answer(m.params.name, m.params.arguments || {}); }
    res.writeHead(200, { 'Content-Type': 'text/event-stream' });
    res.write('event: message\ndata: ' + JSON.stringify({ jsonrpc: '2.0', method: 'notifications/progress', params: {} }) + '\n\n');
    return res.write('event: message\ndata: ' + JSON.stringify({ jsonrpc: '2.0', id: m.id, result }) + '\n\n');
  }
  json(res, 404, {});
}).listen(8766, '127.0.0.1');
