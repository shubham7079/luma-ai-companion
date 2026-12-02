# Luma AI backend

This small Node.js service keeps the OpenAI API key off the Android app. It has no npm dependencies and needs Node.js 20 or newer for built-in `fetch` and `AbortSignal.timeout`.

## Run on your computer

1. Create an API key in the OpenAI Platform. API usage is billed separately from a ChatGPT plan; check your API billing and usage limits before testing.
2. Open PowerShell in the project folder and set the two secrets for this terminal session:

   ```powershell
   $secureKey = Read-Host "Paste your OpenAI API key" -AsSecureString
   $env:OPENAI_API_KEY = [System.Net.NetworkCredential]::new("", $secureKey).Password
   $bytes = New-Object byte[] 32
   [System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
   $token = [Convert]::ToHexString($bytes)
   $env:LUMA_ACCESS_TOKEN = $token
   Write-Host "Enter this access token in Luma: $token"
   $env:HOST = "0.0.0.0"
   node backend/server.mjs
   ```

3. Keep that token available while the server runs. For Android Emulator, use `http://10.0.2.2:8787`; for a physical phone on the same Wi-Fi, use the computer's local IPv4 address, such as `http://192.168.1.20:8787`. Allow Node through Windows Firewall on your private network if prompted.
4. In Luma, open **Settings → AI Knowledge**, enter that backend URL and access token, save, and tap **Test connection**.

Local HTTP is for development on a trusted private network only. For a deployed server, use HTTPS, set `OPENAI_API_KEY` and a long random `LUMA_ACCESS_TOKEN` as server environment secrets, and enter its `https://` URL in Luma. Do not commit secrets, put the OpenAI key in the app, or expose this development server to the public internet. Use server-side rate limits and usage limits before public deployment.

The service handles general text questions in English and Hindi. It sends each question to OpenAI's Responses API with `store: false`; it does not keep a conversation history. Phone commands stay on-device and do not go through the AI backend.
