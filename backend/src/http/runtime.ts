import type { FastifyInstance } from 'fastify';
import { buildApi } from './app.ts';

export type ServerEnvironment = Readonly<Record<string, string | undefined>>;

export interface ServerConfig {
  readonly host: string;
  readonly port: number;
  readonly token: string;
  readonly ownerUserId: string;
}

export function readServerConfig(env: ServerEnvironment): ServerConfig {
  const token = env.FC_AUTH_TOKEN?.trim() ?? '';
  const ownerUserId = env.FC_OWNER_ID?.trim() ?? '';
  if (token.length < 32) {
    throw new Error('FC_AUTH_TOKEN must be configured and at least 32 characters');
  }
  if (!ownerUserId) {
    throw new Error('FC_OWNER_ID must be configured');
  }

  const host = env.HOST?.trim() || '0.0.0.0';
  const rawPort = env.PORT?.trim() || '3000';
  if (!/^\\d+$/.test(rawPort)) {
    throw new Error('PORT must be an integer between 0 and 65535');
  }
  const port = Number(rawPort);
  if (!Number.isSafeInteger(port) || port < 0 || port > 65535) {
    throw new Error('PORT must be an integer between 0 and 65535');
  }

  return { host, port, token, ownerUserId };
}

export async function startServer(
  env: ServerEnvironment = process.env,
): Promise<FastifyInstance> {
  const config = readServerConfig(env);
  const app = buildApi({ token: config.token, ownerUserId: config.ownerUserId });
  try {
    await app.listen({ host: config.host, port: config.port });
    return app;
  } catch (error) {
    await app.close();
    throw error;
  }
}
