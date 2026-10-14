#!/bin/bash
set -e

# ============================================================
# yunwei-platform 一键部署脚本
# 用法: ./deploy.sh <服务器地址>
# 示例: ./deploy.sh 192.168.1.100
# ============================================================

SERVER="${1:-$DEPLOY_SERVER}"
if [ -z "$SERVER" ]; then
    echo "ERROR: 请指定目标服务器地址: ./deploy.sh <IP> 或设置 DEPLOY_SERVER 环境变量"
    exit 1
fi
REMOTE_DIR="/opt/yunwei-platform"
JAR_NAME="yunwei-platform-2.0.0.jar"
SERVICE_NAME="yunwei-platform"

echo "=========================================="
echo "  yunwei-platform 部署脚本"
echo "  目标服务器: $SERVER"
echo "=========================================="

# Step 1: Maven 打包
echo "[1/4] Maven 打包..."
mvn clean package -DskipTests -q
if [ $? -ne 0 ]; then
    echo "ERROR: Maven 打包失败"
    exit 1
fi
echo "  -> 打包完成: target/$JAR_NAME"

# Step 2: 上传 JAR
echo "[2/4] 上传 JAR 到服务器..."
ssh root@$SERVER "mkdir -p $REMOTE_DIR"
scp target/$JAR_NAME root@$SERVER:$REMOTE_DIR/
echo "  -> 上传完成"

# Step 3: 上传 systemd 服务文件（如果本地存在）
if [ -f "yunwei-platform.service" ]; then
    echo "[3/4] 更新 systemd 服务配置..."
    scp yunwei-platform.service root@$SERVER:/etc/systemd/system/
    ssh root@$SERVER "systemctl daemon-reload"
    echo "  -> 服务配置已更新"
else
    echo "[3/4] 跳过 systemd 配置（yunwei-platform.service 不存在）"
fi

# Step 4: 重启服务
echo "[4/4] 重启服务..."
ssh root@$SERVER "systemctl restart $SERVICE_NAME"

# 等待启动
echo "  -> 等待服务启动..."
sleep 8

# 检查状态
STATUS=$(ssh root@$SERVER "systemctl is-active $SERVICE_NAME" 2>/dev/null || echo "inactive")
if [ "$STATUS" = "active" ]; then
    echo "=========================================="
    echo "  部署成功！服务状态: $STATUS"
    echo "=========================================="

    # 健康检查
    echo "执行健康检查..."
    HEALTH=$(ssh root@$SERVER "curl -s http://localhost:8081/api/health" 2>/dev/null || echo "unreachable")
    echo "  -> $HEALTH"
else
    echo "=========================================="
    echo "  ERROR: 部署失败！服务状态: $STATUS"
    echo "  请检查日志: ssh root@$SERVER 'journalctl -u $SERVICE_NAME -n 50'"
    echo "=========================================="
    exit 1
fi
