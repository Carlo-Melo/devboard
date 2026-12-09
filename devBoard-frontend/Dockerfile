FROM node:20-bookworm-slim AS build
WORKDIR /src
COPY package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY angular.json tsconfig*.json ./
COPY src ./src
RUN npm run build -- --configuration production

FROM nginx:stable-alpine
COPY nginx/default.conf /etc/nginx/conf.d/default.conf
COPY nginx/devboard-locations.conf /etc/nginx/devboard-locations.conf
COPY --from=build /src/dist/dev-board-frontend/browser/ /usr/share/nginx/html/
