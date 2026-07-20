export function formatDateTime(str) {
  if (!str) return '-'
  return str.replace('T', ' ').substring(0, 19)
}

export function formatDate(str) {
  if (!str) return '-'
  return str.substring(0, 10)
}

const pad = (value) => String(value).padStart(2, '0')

// API accepts LocalDateTime without an offset, so preserve the user's local selection.
export function formatLocalDateTimeForApi(date) {
  if (!date) return ''
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
    + `T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

export function formatLocalDateForApi(date) {
  if (!date) return ''
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}
