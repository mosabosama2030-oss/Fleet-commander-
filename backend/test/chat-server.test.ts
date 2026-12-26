import assert from 'node:assert/strict';
import { request as httpRequest } from 'node:http';
import type { AddressInfo } from 'node:net';
import { describe, it } from 'node:test';
import { createChatServer } from '../src/http/chat-server.ts';
import type { ChatHttpOrchestrator } from '../src/http/chat-server.ts';
import type { CaptainChatResult, CaptainChatStatus } from '../src/chat/orchestrator.ts';

const TOKEN = 'synthetic-bearer-token-do-not-echo';

interface HttpResponse {
  readonly statusCode: number;
  readonly body: Record<string, unknown>;
  readonly raw: string;
}

function chatResult(status: CaptainChatStatus): CaptainChatResult {
  return {
    status,
    answer: status === 'needs_confirmation'
      ? 'الطلب يحتاج تأكيدًا صريحًا.'
      : status === 'refused'
        ? 'لا توجد أدلة كافية.'
        : 'الإجابة موثقة [S1].',
    guard: status === 'needs_confirmation' ? 'action_requires_confirmation' : 'passed',
    tool: 'shift_state',
    sources: [{
      id: 'S1',
      key: 'shift.status',
      source: { kind: 'fleet_record', ref: 'shift:test-1' },
      evidence: 'VERIFIED',
      asOf: '2026-12-26T07:00:00.000Z',
    }],
    requestId: 'chat-http-request',
    confirmationRequired: status === 'needs_confirmation',
  };
}

async function withServer(
  options: {
    readonly orchestrator: ChatHttpOrchestrator;
    readonly maxBodyBytes?: number;
    readonly maxMessageChars?: number;
  },
  action: (port: number) => Promise<void>,
): Promise<void> {
  const server = createChatServer({
    bearerToken: TOKEN,
    ...options,
  });
  await new Promise<void>((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => resolve());
  });
  const address = server.address() as AddressInfo;
  try {
    await action(address.port);
  } finally {
    await new Promise<void>((resolve, reject) => {
      server.close((error) => error ? reject(error) : resolve());
    });
  }
}

function send(
  port: number,
  options: {
    readonly method: string;
    readonly path: string;
    readonly headers?: Record<string, string>;
    readonly body?: string;
  },
): Promise<HttpResponse> {
  return new Promise((resolve, reject) => {
    const request = httpRequest({
      host: '127.0.0.1',
      port,
      method: options.method,
      path: options.path,
      headers: options.headers,
    }, (response) => {
      const chunks: Buffer[] = [];
      response.on('data', (chunk: Buffer | string) => {
        chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk));
      });
      response.on('end', () => {
        const raw = Buffer.concat(chunks).toString('utf8');
        let body: Record<string, unknown>;
        try {
          body = JSON.parse(raw) as Record<string, unknown>;
        } catch {
          reject(new Error('server returned non-JSON body'));
          return;
        }
        resolve({
          statusCode: response.statusCode ?? 0,
          body,
          raw,
        });
      });
    });
    request.on('error', reject);
    if (options.body !== undefined) request.write(options.body);
    request.end();
  });
}

function validJsonRequest(requestId = 'req-http-1', message = 'ما حالة الوردية؟'): string {
  return JSON.stringify({ request_id: requestId, message });
}

describe('FC-ASST-05 Bearer-protected HTTP chat server', () => {
  it('serves GET /health with a request_id and no authentication requirement', async () => {
    const orchestrator: ChatHttpOrchestrator = {
      run: async () => chatResult('answered'),
    };
    await withServer({ orchestrator }, async (port) => {
      const response = await send(port, { method: 'GET', path: '/health' });
      assert.equal(response.statusCode, 200);
      assert.equal(response.body.status, 'answered');
      assert.equal(typeof response.body.request_id, 'string');
      assert.equal(response.body.answer, 'ok');
      assert.deepEqual(response.body.sources, []);
    });
  });

  it('rejects missing and wrong bearer tokens with 401 without exposing the configured token', async () => {
    let calls = 0;
    const orchestrator: ChatHttpOrchestrator = {
      run: async () => { calls += 1; return chatResult('answered'); },
    };
    await withServer({ orchestrator }, async (port) => {
      for (const authorization of [undefined, 'Bearer wrong-token']) {
        const response = await send(port, {
          method: 'POST',
          path: '/chat',
          headers: {
            'content-type': 'application/json',
            ...(authorization === undefined ? {} : { authorization }),
          },
          body: validJsonRequest(),
        });
        assert.equal(response.statusCode, 401);
        assert.equal(response.body.status, 'refused');
        assert.equal(typeof response.body.request_id, 'string');
        assert.equal(response.raw.includes(TOKEN), false);
      }
      assert.equal(calls, 0);
    });
  });

  it('returns 415 for non-JSON content and 400 for malformed JSON', async () => {
    let calls = 0;
    const orchestrator: ChatHttpOrchestrator = {
      run: async () => { calls += 1; return chatResult('answered'); },
    };
    await withServer({ orchestrator }, async (port) => {
      const unsupported = await send(port, {
        method: 'POST',
        path: '/chat',
        headers: { authorization: `Bearer ${TOKEN}`, 'content-type': 'text/plain' },
        body: 'plain text',
      });
      assert.equal(unsupported.statusCode, 415);
      assert.equal(unsupported.body.error && (unsupported.body.error as Record<string, unknown>).code, 'UNSUPPORTED_MEDIA_TYPE');

      const invalid = await send(port, {
        method: 'POST',
        path: '/chat',
        headers: { authorization: `Bearer ${TOKEN}`, 'content-type': 'application/json' },
        body: '{"broken":',
      });
      assert.equal(invalid.statusCode, 400);
      assert.equal(invalid.body.error && (invalid.body.error as Record<string, unknown>).code, 'VALIDATION_FAILED');
      assert.equal(calls, 0);
    });
  });

  it('returns 413 for an oversized request body and for a message beyond the character limit', async () => {
    const orchestrator: ChatHttpOrchestrator = {
      run: async () => chatResult('answered'),
    };
    await withServer({
      orchestrator,
      maxBodyBytes: 256,
      maxMessageChars: 12,
    }, async (port) => {
      const oversized = await send(port, {
        method: 'POST',
        path: '/chat',
        headers: { authorization: `Bearer ${TOKEN}`, 'content-type': 'application/json' },
        body: 'x'.repeat(300),
      });
      assert.equal(oversized.statusCode, 413);
      assert.equal(oversized.body.error && (oversized.body.error as Record<string, unknown>).code, 'PAYLOAD_TOO_LARGE');

      const longMessage = await send(port, {
        method: 'POST',
        path: '/chat',
        headers: { authorization: `Bearer ${TOKEN}`, 'content-type': 'application/json' },
        body: validJsonRequest('req-long', 'رسالة طويلة تتجاوز الحد'),
      });
      assert.equal(longMessage.statusCode, 413);
      assert.equal(longMessage.body.error && (longMessage.body.error as Record<string, unknown>).code, 'PAYLOAD_TOO_LARGE');
    });
  });

  it('returns 404 for an unknown path with a stable JSON error body', async () => {
    const orchestrator: ChatHttpOrchestrator = {
      run: async () => chatResult('answered'),
    };
    await withServer({ orchestrator }, async (port) => {
      const response = await send(port, { method: 'GET', path: '/unknown' });
      assert.equal(response.statusCode, 404);
      assert.equal(response.body.status, 'refused');
      assert.equal(response.body.error && (response.body.error as Record<string, unknown>).code, 'NOT_FOUND');
      assert.equal(typeof response.body.request_id, 'string');
    });
  });

  it('returns answered, needs_confirmation and refused statuses with request_id and sources', async () => {
    const sequence: CaptainChatStatus[] = ['answered', 'needs_confirmation', 'refused'];
    const orchestrator: ChatHttpOrchestrator = {
      run: async (input) => ({
        ...chatResult(sequence.shift() ?? 'refused'),
        requestId: input.requestId,
      }),
    };
    await withServer({ orchestrator }, async (port) => {
      for (const expected of ['answered', 'needs_confirmation', 'refused'] as const) {
        const response = await send(port, {
          method: 'POST',
          path: '/chat',
          headers: {
            authorization: `Bearer ${TOKEN}`,
            'content-type': 'application/json; charset=utf-8',
          },
          body: validJsonRequest(`req-${expected}`),
        });
        assert.equal(response.statusCode, 200);
        assert.equal(response.body.request_id, `req-${expected}`);
        assert.equal(response.body.status, expected);
        assert.ok(Array.isArray(response.body.sources));
        assert.equal((response.body.sources as unknown[]).length, 1);
      }
    });
  });

  it('converts an unexpected internal exception to a generic 500 without leaking details', async () => {
    const orchestrator: ChatHttpOrchestrator = {
      run: async () => { throw new Error('private database connection string'); },
    };
    await withServer({ orchestrator }, async (port) => {
      const response = await send(port, {
        method: 'POST',
        path: '/chat',
        headers: {
          authorization: `Bearer ${TOKEN}`,
          'content-type': 'application/json',
        },
        body: validJsonRequest(),
      });
      assert.equal(response.statusCode, 500);
      assert.equal(response.body.status, 'refused');
      assert.equal(response.body.error && (response.body.error as Record<string, unknown>).code, 'INTERNAL');
      assert.equal(response.body.answer, 'حدث خطأ داخلي. أعد المحاولة لاحقًا.');
      assert.equal(response.raw.includes('private database'), false);
      assert.equal(response.raw.includes(TOKEN), false);
      assert.equal(typeof response.body.request_id, 'string');
    });
  });
});
