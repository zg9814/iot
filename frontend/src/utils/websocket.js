import SockJS from 'sockjs-client/dist/sockjs'
import { Client } from '@stomp/stompjs'

let stompClient = null
const listeners = {}

export function connectWebSocket(onConnected, onError) {
  stompClient = new Client({
    webSocketFactory: () => new SockJS('/ws'),
    reconnectDelay: 5000,
    heartbeatIncoming: 4000,
    heartbeatOutgoing: 4000,
    onConnect: () => {
      console.log('WebSocket connected')

      // Subscribe to topics
      stompClient.subscribe('/topic/data', (message) => {
        const data = JSON.parse(message.body)
        notifyListeners('data', data)
      })

      stompClient.subscribe('/topic/device', (message) => {
        const data = JSON.parse(message.body)
        notifyListeners('device', data)
      })

      stompClient.subscribe('/topic/alarm', (message) => {
        const data = JSON.parse(message.body)
        notifyListeners('alarm', data)
      })

      if (onConnected) onConnected()
    },
    onStompError: (frame) => {
      console.error('WebSocket error:', frame.headers['message'])
      if (onError) onError(frame)
    }
  })

  stompClient.activate()
}

export function disconnectWebSocket() {
  if (stompClient) {
    stompClient.deactivate()
    stompClient = null
  }
}

export function addListener(type, callback) {
  if (!listeners[type]) listeners[type] = []
  listeners[type].push(callback)
}

export function removeListener(type, callback) {
  if (!listeners[type]) return
  listeners[type] = listeners[type].filter(cb => cb !== callback)
}

function notifyListeners(type, data) {
  if (listeners[type]) {
    listeners[type].forEach(cb => cb(data))
  }
}
