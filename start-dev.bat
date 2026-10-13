@echo off
rem Start EduScrib (backend + frontend) for local testing. Double-click to run.
setlocal
set "ROOT=%~dp0"

echo === EduScrib dev launcher ===

rem Backend needs PostgreSQL on localhost:5432
powershell -NoProfile -Command "if ((Test-NetConnection -ComputerName localhost -Port 5432 -WarningAction SilentlyContinue).TcpTestSucceeded) { exit 0 } else { exit 1 }"
if errorlevel 1 (
  echo [WARN] PostgreSQL is not reachable on localhost:5432. Start it first, then run this file again.
  pause
  exit /b 1
)

rem Install frontend dependencies on first run
if not exist "%ROOT%fe\node_modules" (
  echo Installing frontend dependencies...
  pushd "%ROOT%fe"
  call npm install
  popd
)

rem Backend must be started from be\ so config\application.yml is loaded
echo Starting backend on http://localhost:8080 ...
start "EduScrib BE" /D "%ROOT%be" cmd /k "mvnw.cmd spring-boot:run"

echo Starting frontend on http://localhost:5173 ...
start "EduScrib FE" /D "%ROOT%fe" cmd /k "npm run dev"

echo Waiting for the frontend, then opening the browser...
timeout /t 12 /nobreak >nul
start "" http://localhost:5173

echo.
echo Two windows are running (EduScrib BE / EduScrib FE). Close them to stop.
echo Demo admin: admin@eduscrib.local / Admin@123
endlocal
