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
  { name: 'create_online_payment_order', inputSchema: { type: 'object', properties: { confirmOrder: { type: 'boolean' } } } },
  { name: 'create_wallet_order', inputSchema: { type: 'object', properties: { confirmOrder: { type: 'boolean' } } } },
  { name: 'select_saved_address', inputSchema: { type: 'object', properties: { addressId: { type: 'string' } }, required: ['addressId'] } },
  { name: 'update_cart', inputSchema: { type: 'object', properties: {} } },
  { name: 'get_payment_methods', inputSchema: { type: 'object', properties: {} } },
];
// Ordering, after an address is picked. Three made-up addresses: one works, one hangs up just as the
// order is placed, one refuses it.
const places = { Home: '11111111-1111-1111-1111-111111111111', Dropped: '22222222-2222-2222-2222-222222222222', Closed: '33333333-3333-3333-3333-333333333333' };
const addressSummary = 'Here are 3 saved address(es):\n\n1. Home: Flat 9, Made Up Tower, Gurugram 122001\n2. Dropped: 1 Nowhere Lane, Gurugram 122001\n3. Closed: 2 Nowhere Lane, Gurugram 122001\n\n---\n[SYSTEM NOTE: use the ids.]\n\nAddress IDs:\n' +
  Object.keys(places).map((n, i) => (i + 1) + '. "' + n + '" → ID: ' + places[n]).join('\n');
let at = null, cart = [], orderNo = 0;
const catalog = {
  milk: [['v-milk', 'Amul Taaza Toned Milk', '500 ml', 2900], ['v-gold', 'Amul Gold Milk', '1 L', 7200], ['v-old', 'Sold Out Milk', '1 L', 100, true]],
  onion: [['v-onion', 'Fresh Onion', '1 kg', 4500]], capsicum: [['v-caps', 'Green Capsicum', '250 g', 2500]],
  carrot: [['v-carrot', 'Carrot', '500 g', 3300]], paneer: [['v-paneer', 'Fresh Paneer', '200 g', 9500]],
  ghost: [['v-ghost', 'Ghost Item', '1 pc', 1000]],
};
const found = q => ({ products: (catalog[q] || []).map(p => ({ productVariantId: p[0], storeProductId: 's-' + p[0], name: p[1], formattedPacksize: p[2], sellingPrice: p[3], outOfStock: !!p[4] })) });
const structured = (o, text) => ({ content: [{ type: 'text', text: text || JSON.stringify(o) }], structuredContent: o });
const refuse = text => ({ isError: true, content: [{ type: 'text', text }] });
const toPay = () => cart.reduce((sum, c) => { const p = Object.values(catalog).flat().find(p => p[0] === c.productVariantId); return sum + p[3] * c.quantity; }, 0) / 100;
function order(args, online) {
  if (!at) return refuse('Error: Store context missing.');
  if (!cart.length) return refuse('Error: Cart is empty');
  if (!args.confirmOrder) return { content: [{ type: 'text', text: 'Cart preview\nItem total: ₹' + toPay() + '\nHandling fee: ₹5\nTo pay: ₹' + (toPay() + 5) }] };
  if (at === places.Closed) return refuse('Error: The store is closed right now');
  const id = 'ORD' + (10000 + ++orderNo);
  return structured(online ? { orderId: id, paymentLink: 'https://pay.example/' + id } : { orderId: id, status: 'PLACED' }, 'Order placed. Order ID: ' + id + (online ? '. Pay here: https://pay.example/' + id : ''));
}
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
  if (name === 'list_saved_addresses') return structured({ summary: addressSummary }, addressSummary);
  if (name === 'select_saved_address') { at = args.addressId; return structured({ ok: true }); }
  if (name === 'search_products' && at) return structured(found(args.query));
  // The stand-in's cart quietly loses "Ghost Item", as a shop might an item that has just run out.
  if (name === 'update_cart') { cart = args.cartItems.filter(c => c.productVariantId !== 'v-ghost'); return structured({ ok: true }); }
  if (name === 'view_cart' && at) return structured({ items: cart, isEmpty: !cart.length, totalItems: cart.length });
  if (name === 'get_payment_methods' && at) return structured({ methods: [{ type: 'COD', available: cart.reduce((n, c) => n + c.quantity, 0) < 10 }, { type: 'ONLINE', available: true }] }, 'You can pay by cash on delivery or online.');
  if (name === 'create_order') return order(args, false);
  if (name === 'create_online_payment_order') return order(args, true);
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
    else {
      const a = m.params.arguments || {};
      called.push(m.params.name + (a.confirmOrder ? ':confirm' : ''));
      // The line drops after the order has reached the shop.
      if (a.confirmOrder && at === places.Dropped) return res.socket.destroy();
      result = answer(m.params.name, a);
    }
    res.writeHead(200, { 'Content-Type': 'text/event-stream' });
    res.write('event: message\ndata: ' + JSON.stringify({ jsonrpc: '2.0', method: 'notifications/progress', params: {} }) + '\n\n');
    return res.write('event: message\ndata: ' + JSON.stringify({ jsonrpc: '2.0', id: m.id, result }) + '\n\n');
  }
  json(res, 404, {});
}).listen(8766, '127.0.0.1');
