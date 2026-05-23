@echo off
setlocal EnableExtensions
cd /d "%~dp0.."

if /i "%~1"=="-SkipPull" goto UP
if /i "%~1"=="/SkipPull" goto UP

echo ==^> PVSystem dev deps (linux/amd64): pull redis + zlm via mirror
docker pull --platform linux/amd64 docker.m.daocloud.io/library/redis:7-alpine
if errorlevel 1 goto FAIL
docker tag docker.m.daocloud.io/library/redis:7-alpine redis:7-alpine

docker pull --platform linux/amd64 docker.m.daocloud.io/zlmediakit/zlmediakit:master
if errorlevel 1 goto FAIL
docker tag docker.m.daocloud.io/zlmediakit/zlmediakit:master zlmediakit/zlmediakit:master

:UP
echo ==^> start redis + zlm
docker compose -f docker-compose.yml up -d --pull never redis zlm
if errorlevel 1 goto FAIL

docker compose -f docker-compose.yml ps redis zlm
echo.
echo Redis + ZLM ready.
exit /b 0

:FAIL
echo Failed. Check Docker Desktop is running.
exit /b 1
