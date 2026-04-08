<h1 align="center">Parental Monitor v1</h1>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-Android-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" />
  <img src="https://img.shields.io/badge/Node.js-Backend-339933?style=for-the-badge&logo=nodedotjs&logoColor=white" />
  <img src="https://img.shields.io/badge/Status-Superseded-888888?style=for-the-badge" />
</p>

<p align="center"><b>Family safety monitoring app with Android client and web dashboard</b></p>

> **Note:** This is v1. See [parental-monitor-v2](https://github.com/abhiiibabariya-dev/parental-monitor-v2) for the improved version.

---

## Overview

A parental monitoring application consisting of an Android app (Kotlin) and a Node.js backend with web dashboard. Designed for family safety with features like app install tracking, notification monitoring, and screen/camera capture services.

## Architecture

```
┌──────────────────┐     ┌──────────────────┐     ┌──────────────────┐
│   Android App    │────▶│   Node.js API    │────▶│  Web Dashboard   │
│   (Kotlin)       │     │   (Express)      │     │  (JavaScript)    │
└──────────────────┘     └──────────────────┘     └──────────────────┘
```

## Features

- **App install tracking** -- monitors new app installations
- **Notification listener** -- captures device notifications
- **Camera capture service** -- periodic image capture
- **Screen capture** -- screenshot monitoring
- **Boot receiver** -- auto-start on device boot
- **Sync service** -- reliable data sync with backend
- **Web dashboard** -- real-time monitoring interface

## Tech Stack

| Component | Technology |
|-----------|-----------|
| Mobile App | Kotlin (Android) |
| Backend | Node.js, Express.js |
| Database | sql.js |
| Dashboard | HTML/CSS/JavaScript |

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.
