@echo off
rem Stop EduScrib (backend + frontend) started by start-dev.bat.
echo === Stopping EduScrib ===

rem Close the launcher windows together with their child processes
taskkill /FI "WINDOWTITLE eq EduScrib BE*" /T /F >nul 2>&1
taskkill /FI "WINDOWTITLE eq EduScrib FE*" /T /F >nul 2>&1

rem Fallback: kill whatever still listens on the backend (8080) and frontend (5173) ports
for %%P in (8080 5173) do (
  for /f "tokens=5" %%I in ('netstat -ano ^| findstr /R /C:":%%P .*LISTENING"') do (
    echo Stopping process %%I on port %%P
    taskkill /PID %%I /T /F >nul 2>&1
  )
)

echo Done. PostgreSQL is left running.
timeout /t 3 /nobreak >nul
