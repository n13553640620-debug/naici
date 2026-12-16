@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo 奶词网页版本地服务已启动
echo 电脑访问：http://localhost:8765/index.html
echo 手机访问：http://本机局域网IP:8765/index.html
python -m http.server 8765 --bind 0.0.0.0
