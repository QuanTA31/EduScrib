# syntax=docker/dockerfile:1
# EduScrib web image: static React build served by Caddy, which also proxies /api to the backend
# and obtains the HTTPS certificate. Build context: fe/   (docker build -t eduscrib-web fe)

FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
RUN npm run build

# SKINSYNC demo: a separate, unrelated project hosted alongside EduScrib only to share the server.
# Pulled straight from its public GitHub repo at build time, served on its own hostname (see Caddyfile).
FROM node:22-alpine AS skinsync
ARG SKINSYNC_REF=main
ADD https://github.com/QuanTA31/Skinsync.git#${SKINSYNC_REF} /skinsync
WORKDIR /skinsync
RUN --mount=type=cache,target=/root/.npm npm ci && npm run build

FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /src/dist /srv
COPY --from=skinsync /skinsync/dist /srv-skinsync
EXPOSE 80 443
