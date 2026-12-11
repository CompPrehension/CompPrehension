import { defineConfig } from '@playwright/test';

const baseURL = 'http://127.0.0.1:4174';

export default defineConfig({
    testDir: './src/test/js',
    outputDir: './target/playwright',
    use: { baseURL, channel: 'chrome' },
    webServer: {
        command: 'npm run preview -- --mode mock --host 127.0.0.1 --port 4174 --strictPort',
        env: { BROWSER: 'none' },
        url: baseURL,
    },
});
