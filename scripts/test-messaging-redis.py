"""Run the opted-in relay test against a private, disposable loopback Redis."""
import os
from pathlib import Path
import secrets
import socket
import subprocess
import tempfile
import time

root = Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory(dir=root / 'runtime', prefix='m3-') as folder:
    with socket.socket() as probe:
        probe.bind(('127.0.0.1', 0))
        port = probe.getsockname()[1]
    password = secrets.token_hex(32)
    config = Path(folder) / 'local.conf'
    config.write_text(f'bind 127.0.0.1\nport {port}\nsave ""\nappendonly no\nrequirepass {password}\n', encoding='ascii')
    server = subprocess.Popen(['redis-server', config.name], cwd=folder, stdout=subprocess.DEVNULL,
                              stderr=subprocess.DEVNULL, creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
    try:
        for _ in range(50):
            if server.poll() is not None:
                raise RuntimeError('Private Redis failed to start')
            try:
                with socket.create_connection(('127.0.0.1', port), .3) as conn:
                    conn.sendall(b'PING\r\n')
                    if not conn.recv(128).startswith(b'-NOAUTH'):
                        raise RuntimeError('Expected password protection')
                    break
            except OSError:
                time.sleep(.1)
        else:
            raise RuntimeError('Private Redis unavailable')
        env = dict(os.environ, TCM_M3_REDIS='1', TCM_MESSAGING_REDIS_NAMESPACE='test_'+secrets.token_hex(12),
                   TCM_MESSAGING_REDIS_HOST='127.0.0.1', TCM_MESSAGING_REDIS_PORT=str(port),
                   TCM_MESSAGING_REDIS_PASSWORD=password, TCM_M2_BROWSER='1')
        env.pop('TCM_MESSAGING_REDIS_USERNAME', None)
        env['TCM_MESSAGING_REDIS_SSL'] = 'false'
        raise SystemExit(subprocess.call(['pwsh', '-NoProfile', '-File', 'scripts/test-qa-isolated.ps1',
                                          '-TestPattern', 'MessageRelayTest,DirectMessageBrowserTest'], cwd=root, env=env))
    finally:
        if server.poll() is None:
            server.terminate()
        server.wait(timeout=10)
