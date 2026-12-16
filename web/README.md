# 奶词 网页版 / PWA

不用 Mac、不用 Xcode，iPhone Safari 直接可用；支持「添加到主屏幕」。

## 方式一：电脑局域网访问（马上能用）

1. 电脑双击 `start-server.bat`，或在本目录执行：
   ```powershell
   python -m http.server 8765 --bind 0.0.0.0
   ```
2. iPhone 和电脑连接同一个 Wi-Fi。
3. iPhone 用 Safari / Chrome 打开：`http://电脑局域网IP:8765/index.html`
4. 浏览器「分享/菜单」→「添加到主屏幕」，桌面会出现奶蛙树林图标。

注意：此方式需要电脑一直开着并运行服务；HTTP 局域网下 Service Worker 离线缓存不会启用，词典发音需要联网。

## 方式二：部署到 HTTPS（推荐长期使用）

把本目录上传到任意免费静态托管即可，例如：

- Netlify Drop（把 `web` 文件夹拖进去即可获得 HTTPS 网址）
- Cloudflare Pages
- GitHub Pages

部署后用 iPhone Safari / Chrome 打开生成的 HTTPS 网址，再「添加到主屏幕」。HTTPS 下 Service Worker 会缓存全部词库/图片/音效，可离线打开；单词词典音频首次播放需要联网，失败时回退系统语音。

## 功能

- 四六级词库 CET-4 1500 + CET-6 1500，支持 CET-4 / CET-6 / 混合
- 看词选义、看义选词、选词填空、拼写单词、听音选词
- 单词语音：优先有道词典在线音频，失败回退系统语音
- 答对/答错音效，升级播放奶蛙捧腹笑音效 + 当前角色捧腹笑动画
- 每日打卡领 1 瓶野生蛙奶，喂养 +5 成长，经验满后手动升级
- 奶蛙家族 11 个形态收集，Lv.15 全收集解锁《最后的晚餐》奖励海报
- 进度保存在浏览器 localStorage
