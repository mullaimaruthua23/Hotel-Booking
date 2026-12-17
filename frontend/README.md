# Hotel Booking · React client

Follow the [root setup guide](../README.md) to start the API before signing in.

Run `npm ci` followed by `npm run dev`. The client uses `/api` through the Vite dev proxy by default. Set `VITE_API_URL` in `.env.local` to change that URL. Vite embeds these variables in the browser bundle, so keep secrets on the server.

Run `npm run build` to create the production bundle in `dist/`.
