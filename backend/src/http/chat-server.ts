import { createHash, randomUUID, timingSafeEqual } from 'node:crypto';
import { createServer } from 'node:http';
import type { IncomingMessage, Server, ServerResponse } from 'node:http';
import { isToolName } from '../chat/tool-contract.ts';
import type { CaptainChatInput, CaptainChatResult } from '../chat/orchestrator.ts';

export interface ChatHttpOrchestrator {
  run(input: CaptainChatInput): Promise<CaptainChatResult>;
}

export interface ChatHttpServerOptions {
  /** Supply from the server's secret environment/configuration; never returned or logged. */
  readonly bearerToken: string;
  readonly orchestrator: ChatHttpOrchestrator;
  readonly maxBodyBytes?: number;
  readonly maxMessageChars?: number;
}

interface HttpErrorBody {
  readonly request_id: string;
  readonly status: 'refused';
  readonly answer: string;
  readonly guard: 'no_evidence';
  readonly sources: readonly [];
  readonly error: {
    readonly code: string;
    readonly message: string;
  };
}

const DEFAULT_MAX_BODY_BYTES = 16 * 1024;
const DEFAULT_MAX_MESSAGE_CHARS = 4_000;

class PayloadTooLargeError extends Error {
  constructor() {
    super('payload too large');
    this.name = 'PayloadTooLargeError';
  }
}

class InvalidJsonError extends Error {
  constructor() {
    super('invalid json');
    this.name = 'InvalidJsonError';
  }
}

class UnsupportedMediaTypeError extends Error {
  constructor() {
    super('unsupported media type');
    this.name = 'UnsupportedMediaTypeError';
  }
}

function sendJson(
  response: ServerResponse,
  statusCode: number,
  body: unknown,
): void {
  const encoded = Buffer.from(JSON.stringify(body), 'utf8');
  response.writeHead(statusCode, {
    'content-type': 'application/json; charset=utf-8',
    'content-length': encoded.byteLength,
    'cache-control': 'no-store',
    'x-content-type-options': 'nosniff',
  });
  response.end(encoded);
}

function errorBody(
  requestId: string,
  code: string,
  message: string,
): HttpErrorBody {
  return Object.freeze({
    request_id: requestId,
    status: 'refused',
    answer: message,
    guard: 'no_evidence',
    sources: Object.freeze([]) as readonly [],
    error: Object.freeze({ code, message }),
  });
}

/**
 * Hash both bearer tokens to fixed-length digests before timingSafeEqual.
 * Token contents are never included in response bodies, logs, or diagnostics.
 */
function bearerMatches(header: string | undefined, expectedToken: string): boolean {
  if (typeof header !== 'string' || expectedToken.length === 0) return false;
  const match = /^Bearer\s+([^\s]+)$/i.exec(header.trim());
  if (!match?.[1]) return false;

  const suppliedDigest = createHash('sha256').update(match[1], 'utf8').digest();
  const expectedDigest = createHash('sha256').update(expectedToken, 'utf8').digest();
  const digestMatches = timingSafeEqual(suppliedDigest, expectedDigest);
  return digestMatches && match[1].length === expectedToken.length;
}

function isPlainRecord(value: unknown): value is Record<string, unknown> {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) return false;
  const prototype = Object.getPrototypeOf(value);
  return prototype === Object.prototype || prototype === null;
}

function contentTypeIsJson(header: string | undefined): boolean {
  if (typeof header !== 'string') return false;
  const mediaType = header.split(';', 1)[0]?.trim().toLowerCase();
  return mediaType === 'application/json';
}

function readJsonBody(
  request: IncomingMessage,
  maximumBytes: number,
): Promise<unknown> {
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = [];
    let receivedBytes = 0;
    let settled = false;

    request.on('data', (chunk: Buffer | string) => {
      if (settled) return;
      const buffer = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk);
      receivedBytes += buffer.byteLength;
      if (receivedBytes > maximumBytes) {
        settled = true;
        reject(new PayloadTooLargeError());
        request.resume();
        return;
      }
      chunks.push(buffer);
    });

    request.on('end', () => {
      if (settled) return;
      settled = true;
      try {
        const text = Buffer.concat(chunks).toString('utf8');
        resolve(JSON.parse(text) as unknown);
      } catch {
        reject(new InvalidJsonError());
      }
    });

    request.on('error', (error: Error) => {
      if (settled) return;
      settled = true;
      reject(error);
    });
  });
}

function parseChatInput(
  value: unknown,
  fallbackRequestId: string,
  maximumMessageChars: number,
): { readonly input: CaptainChatInput; readonly requestId: string } {
  if (!isPlainRecord(value)) {
    throw new InvalidJsonError();
  }
  const allowed = new Set(['request_id', 'message', 'tool_name', 'tool_input']);
  if (Object.keys(value).some((key) => !allowed.has(key))) {
    throw new InvalidJsonError();
  }

  const requestId = value['request_id'] === undefined
    ? fallbackRequestId
    : value['request_id'];
  if (typeof requestId !== 'string' || requestId.trim() === '' || requestId.length > 128) {
    throw new InvalidJsonError();
  }

  const message = value['message'];
  if (typeof message !== 'string' || message.trim() === '') {
    throw new InvalidJsonError();
  }
  if (message.length > maximumMessageChars) {
    throw new PayloadTooLargeError();
  }

  const toolName = value['tool_name'];
  if (toolName !== undefined && (typeof toolName !== 'string' || !isToolName(toolName))) {
    throw new InvalidJsonError();
  }

  const input: CaptainChatInput = {
    requestId,
    message,
    ...(toolName === undefined ? {} : { toolName }),
    ...(Object.prototype.hasOwnProperty.call(value, 'tool_input') ? { toolInput: value['tool_input'] } : {}),
  };
  return Object.freeze({ input: Object.freeze(input), requestId });
}

function responseBody(result: CaptainChatResult): Readonly<Record<string, unknown>> {
  return Object.freeze({
    request_id: result.requestId,
    status: result.status,
    answer: result.answer,
    guard: result.guard,
    tool: result.tool,
    confirmation_required: result.confirmationRequired,
    sources: result.sources,
  });
}

async function handleRequest(
  request: IncomingMessage,
  response: ServerResponse,
  options: ChatHttpServerOptions,
  maximumBodyBytes: number,
  maximumMessageChars: number,
): Promise<void> {
  let pathname: string;
  try {
    const host = request.headers.host ?? 'localhost';
    pathname = new URL(request.url ?? '/', `http://${host}`).pathname;
  } catch {
    sendJson(response, 400, errorBody(randomUUID(), 'BAD_REQUEST', 'عنوان الطلب غير صالح.'));
    return;
  }

  if (request.method === 'GET' && pathname === '/health') {
    sendJson(response, 200, {
      request_id: randomUUID(),
      status: 'answered',
      answer: 'ok',
      sources: [],
    });
    return;
  }

  if (request.method !== 'POST' || pathname !== '/chat') {
    sendJson(response, 404, errorBody(randomUUID(), 'NOT_FOUND', 'المسار المطلوب غير موجود.'));
    return;
  }

  const fallbackRequestId = randomUUID();
  if (!bearerMatches(request.headers.authorization, options.bearerToken)) {
    sendJson(response, 401, errorBody(fallbackRequestId, 'UNAUTHENTICATED', 'رمز الوصول غير صالح أو غير موجود.'));
    return;
  }

  if (!contentTypeIsJson(request.headers['content-type'])) {
    sendJson(response, 415, errorBody(fallbackRequestId, 'UNSUPPORTED_MEDIA_TYPE', 'نوع المحتوى المقبول هو application/json فقط.'));
    return;
  }

  try {
    const body = await readJsonBody(request, maximumBodyBytes);
    const parsed = parseChatInput(body, fallbackRequestId, maximumMessageChars);
    const result = await options.orchestrator.run(parsed.input);
    sendJson(response, 200, responseBody(result));
  } catch (error) {
    if (error instanceof PayloadTooLargeError) {
      sendJson(response, 413, errorBody(fallbackRequestId, 'PAYLOAD_TOO_LARGE', 'حجم الطلب يتجاوز الحد المسموح.'));
      return;
    }
    if (error instanceof InvalidJsonError) {
      sendJson(response, 400, errorBody(fallbackRequestId, 'VALIDATION_FAILED', 'صيغة JSON أو حقول الطلب غير صالحة.'));
      return;
    }
    sendJson(response, 500, errorBody(fallbackRequestId, 'INTERNAL', 'حدث خطأ داخلي. أعد المحاولة لاحقًا.'));
  }
}

/** Creates a dependency-free node:http server for GET /health and Bearer-protected POST /chat. */
export function createChatServer(options: ChatHttpServerOptions): Server {
  if (typeof options.bearerToken !== 'string' || options.bearerToken.trim() === '') {
    throw new Error('chat server bearer token must be configured');
  }
  const maximumBodyBytes = options.maxBodyBytes ?? DEFAULT_MAX_BODY_BYTES;
  const maximumMessageChars = options.maxMessageChars ?? DEFAULT_MAX_MESSAGE_CHARS;
  if (!Number.isSafeInteger(maximumBodyBytes) || maximumBodyBytes < 256 || maximumBodyBytes > 1_048_576) {
    throw new RangeError('maxBodyBytes must be an integer in 256..1048576');
  }
  if (!Number.isSafeInteger(maximumMessageChars) || maximumMessageChars < 1 || maximumMessageChars > 32_000) {
    throw new RangeError('maxMessageChars must be an integer in 1..32000');
  }

  return createServer((request, response) => {
    void handleRequest(request, response, options, maximumBodyBytes, maximumMessageChars);
  });
}
