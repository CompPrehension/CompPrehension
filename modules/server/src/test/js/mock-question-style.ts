import { readFile } from 'node:fs/promises';
import type { Plugin, PreviewServer, ViteDevServer } from 'vite';

function serveQuestionStyle(server: ViteDevServer | PreviewServer) {
    server.middlewares.use('/api/domains/type_eval_dt/question-style', (_request, response, next) => {
        readFile('../domains/src/main/resources/domains/type-evaluation-question.css').then(css => {
            response.setHeader('Content-Type', 'text/css; charset=utf-8');
            response.end(css);
        }, next);
    });
}

export const mockQuestionStyle: Plugin = {
    name: 'compph:mock-question-style',
    configureServer: serveQuestionStyle,
    configurePreviewServer: serveQuestionStyle,
};
