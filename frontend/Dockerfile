# syntax=docker/dockerfile:1
#
# The web app as a container image, in two stages:
#   1. "build": Node.js type-checks and bundles the React app into static files (dist/)
#   2. runtime: Caddy, a small web server, serves those files and forwards /api and /ws
#      to the backend. With a real domain name it also gets an HTTPS certificate by itself.

# ---------- 1. Build ----------
FROM --platform=$BUILDPLATFORM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# ---------- 2. Runtime ----------
FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /src/dist /srv
