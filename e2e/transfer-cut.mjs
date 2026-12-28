import { once } from 'node:events';
import { createServer, request } from 'node:http';
import { origin } from './cloud-ui.mjs';

// A loopback-only proxy for the disposable test API. Keep the original Content-Length
// while forwarding a prefix so both the browser and Ktor see an unfinished transfer.
export async function testLink({ android = false } = {}) {
  let hold;
  let offline = false;
  const server = createServer((incoming, outgoing) => {
    const url = new URL(incoming.url, origin);
    if (url.origin !== origin) return outgoing.destroy();
    if (android && incoming.method === 'POST' && ['/offline', '/online'].includes(url.pathname)) {
      offline = url.pathname === '/offline';
      outgoing.writeHead(204).end();
      return;
    }
    if (offline || !url.pathname.startsWith('/api/')) return outgoing.destroy();
    const rule = hold?.path === url.pathname ? hold : null;
    if (rule?.disconnect) return outgoing.destroy(); // Block transparent retries until we reconnect.
    const upstream = request(url, { method: incoming.method, headers: incoming.headers });
    const close = () => {
      upstream.destroy();
      outgoing.destroy();
    };
    if (rule) rule.disconnect = close;
    outgoing.on('close', () => { if (!outgoing.writableFinished) close(); });
    incoming.on('error', close);
    upstream.on('error', close);
    const pipe = (src, dst, interrupt) => {
      if (!interrupt) return src.pipe(dst);
      src.on('data', chunk => {
        const count = Math.min(chunk.length, rule.limit - rule.bytes);
        if (count > 0) dst.write(chunk.subarray(0, count));
        rule.bytes += count;
      });
    };
    upstream.on('response', response => {
      outgoing.writeHead(response.statusCode, response.headers);
      response.on('error', close);
      pipe(response, outgoing, rule && incoming.method === 'GET');
    });
    pipe(incoming, upstream, rule && incoming.method === 'POST');
  });
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  const port = server.address().port;
  return {
    port,
    proxy: { server: 'http://127.0.0.1:' + port, bypass: '<-loopback>' },
    hold(path, limit) { hold = { path, limit, bytes: 0 }; },
    bytes: () => hold.bytes,
    cut: () => hold.disconnect(),
    restore() { hold?.disconnect?.(); hold = null; },
    close() {
      hold?.disconnect?.();
      server.closeAllConnections();
      server.close();
    },
  };
}
