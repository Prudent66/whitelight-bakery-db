// Temporary local receiver for the in-browser database backup export.
// Listens on localhost only, writes the first POST body to the output
// path given as argv[2], then exits. Used by the Stage 1 backup flow.
import http from 'http';
import fs from 'fs';
import path from 'path';

const OUT = path.resolve(process.argv[2]);
const PORT = Number(process.argv[3] || 49123);
const server = http.createServer((req, res) => {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', '*');
  if (req.method === 'OPTIONS') {
    res.writeHead(204);
    res.end();
    return;
  }
  if (req.method === 'POST') {
    const chunks = [];
    req.on('data', (c) => chunks.push(c));
    req.on('end', () => {
      const buf = Buffer.concat(chunks);
      fs.mkdirSync(path.dirname(OUT), { recursive: true });
      fs.writeFileSync(OUT, buf);
      res.writeHead(200);
      res.end('saved ' + buf.length);
      console.log('saved ' + buf.length + ' bytes to ' + OUT);
      setTimeout(() => process.exit(0), 500);
    });
  } else {
    res.writeHead(405);
    res.end();
  }
});
server.listen(PORT, '127.0.0.1', () => console.log('listening on ' + PORT));
