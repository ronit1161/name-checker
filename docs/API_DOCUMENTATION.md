# API Documentation

## Check a username

```http
GET /api/v1/usernames/check?username=ronit
Accept: application/json
```

The endpoint performs an exact, case-sensitive existence check. Accepted characters are ASCII letters (`A-Z`, `a-z`), digits, and underscore. The default length is 1–64 characters.

### Existing username — HTTP 200

```json
{
  "username": "ronit",
  "available": false,
  "message": "Username is already taken",
  "responseTimeMs": 1.25
}
```

### Missing username — HTTP 200

```json
{
  "username": "ronit123",
  "available": true,
  "message": "Username is available",
  "responseTimeMs": 1.85
}
```

`responseTimeMs` is measured around the repository existence call. It is a backend lookup-call metric, not complete API response duration or pure MySQL execution time.

### Invalid, empty, or missing input — HTTP 400

Invalid characters, a value beyond the configured maximum, or an empty value return a JSON `Bad Request`. Omitting the query parameter returns HTTP 400 with a required-parameter message.

### Server/data-access failure — HTTP 500

Unexpected failures return a generic JSON `Internal Server Error`; the underlying exception is logged by the backend and is not sent to the client.

## CORS

The API allows GET and OPTIONS from `FRONTEND_ORIGIN`, defaulting to `http://localhost:5173`.
