# syntax=docker/dockerfile:1

FROM node:20-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
# US-16: the Stripe publishable key is built into the bundle; empty means FAKE mode only
ARG VITE_STRIPE_PUBLISHABLE_KEY=
ENV VITE_STRIPE_PUBLISHABLE_KEY=$VITE_STRIPE_PUBLISHABLE_KEY
# D4: demo tokens by role (see demoTokens in vite.config.ts); empty for every other build.
ARG BARKITO_DEMO_TOKENS=
RUN BARKITO_DEMO_TOKENS="$BARKITO_DEMO_TOKENS" npm run build

FROM nginxinc/nginx-unprivileged:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
