import { startServer } from './runtime.ts';

async function main(): Promise<void> {
  const app = await startServer();
  console.info(`Fleet Commander development API listening at ${app.server.address()}`);

  let shuttingDown = false;
  const shutdown = async (signal: string): Promise<void> => {
    if (shuttingDown) return;
    shuttingDown = true;
    console.info(`Received ${signal}; closing HTTP server`);
    try {
      await app.close();
    } catch (error) {
      console.error('HTTP server shutdown failed', error);
      process.exitCode = 1;
    }
  };

  process.once('SIGINT', () => void shutdown('SIGINT'));
  process.once('SIGTERM', () => void shutdown('SIGTERM'));
}

main().catch((error: unknown) => {
  console.error('Fleet Commander API failed to start', error);
  process.exitCode = 1;
});
