//go:build windows

package engine

import "errors"

// dupTunFD 在桌面（Windows 单测）上没有意义：订阅模式的 mihomo 内核只在
// Android 上跑。返回错误，让调用方退回「直接用原 fd」的老行为。
func dupTunFD(fd int) (int, error) {
	return -1, errors.New("데스크톱 구성 DUP tun fd를 지원하지 않습니다")
}

// closeTunFD 对应 dupTunFD 的失败路径：没有副本可关。
func closeTunFD(fd int) {}
