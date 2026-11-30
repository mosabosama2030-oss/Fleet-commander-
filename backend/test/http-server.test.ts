import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { readServerConfig, startServer } from '../src/http/runtime.ts';

const TOKEN = 'test-token-that-is-at-least-32-characters-long';
const OWNER = 'captain-test';

describe('HTTP server runtime configuration', () => {
  it('uses container-friendly host and default port', () => {
    assert.deepEqual(readServerConfig({ FC_AUTH_TOKEN: TOKEN, FC_OWNER_ID: OWNER }), {
      host: '0.0.0.0',
      port: 3000,
      token: TOKEN,
      ownerUserId: OWNER,
    });
  });

  it('accepts explicit host and valid port including ephemeral port zero', () => {
    assert.deepEqual(
      readServerConfig({ FC_AUTH_TOKEN: TOKEN, FC_OWNER_ID: OWNER, HOST: '127.0.0.1', PORT: '0' }),
      { host: '127.0.0.1', port: 0, token: TOKEN, ownerUserId: OWNER },
    );
  });

  it('fails closed when credentials are absent or weak', () => {
    assert.throws(() => readServerConfig({ FC_OWNER_ID: OWNER }), /FC_AUTH_TOKEN/);
    assert.throws(() => readServerConfig({ FC_AUTH_TOKEN: 'short', FC_OWNER_ID: OWNER }), /FC_AUTH_TOKEN/);
    assert.throws(() => readServerConfig({ FC_AUTH_TOKEN: TOKEN }), /FC_OWNER_ID/);
  });

  it('rejects malformed and out-of-range ports', () => {
    for (const PORT of ['abc', '-1', '65536', '1.5']) {
      assert.throws(() => readServerConfig({ FC_AUTH_TOKEN: TOKEN, FC_OWNER_ID: OWNER, PORT }), /PORT/);
    }
  });

  it('listens on a real ephemeral HTTP port and closes cleanly', async () => {
    const app = await startServer({
      FC_AUTH_TOKEN: TOKEN,
      FC_OWNER_ID: OWNER,
      HOST: '127.0.0.1',
      PORT: '0',
    });
    try {
      const address = app.server.address();
      assert.ok(address && typeof address === 'object');
      const response = await fetch(`http://127.0.0.1:${address.port}/health`);
      assert.equal(response.status, 200);
      assert.deepEqual(await response.json(), {
        status: 'ok',
        storage: 'memory-ephemeral',
        mode: 'single-captain-development',
      });
    } finally {
      await app.close();
    }
  });
});
