"""Друг заходит в мир через настоящий узел e4mc. Запуск: relay.py Wavelauncher.jar [java]; без java ищет ту, что скачал лаунчер."""
import functools, glob, json, os, re, socket, struct, subprocess, sys, threading, time

print = functools.partial(print, flush=True)

def number(v):
    b = b''
    while v & ~127:
        b += bytes([v & 127 | 128])
        v >>= 7
    return b + bytes([v])

def read(s):
    def n():
        r = i = 0
        while True:
            b = s.recv(1)
            if not b: raise EOFError
            r |= (b[0] & 127) << 7 * i
            i += 1
            if b[0] < 128: return r
    size, b = n(), b''
    while len(b) < size:
        d = s.recv(size - len(b))
        if not d: raise EOFError
        b += d
    return b

def packet(s, b): s.sendall(number(len(b)) + b)
def text(t): return number(len(t.encode())) + t.encode()

def ask(host, where):
    """Тот же вопрос, который задаёт игра в списке серверов."""
    with socket.create_connection((where, 25565), 15) as s:
        s.settimeout(15)
        packet(s, b'\0' + number(767) + text(host) + struct.pack('>H', 25565) + b'\1')
        packet(s, b'\0')
        b = read(s)[1:]
        return json.loads(b[1 + (b[0] > 127) + (b[0] > 127 and b[1] > 127):])

def world(door):
    while True:
        s, _ = door.accept()
        with s:
            try:
                read(s); read(s)
                packet(s, b'\0' + text(json.dumps({'version': {'name': 'test', 'protocol': 767}, 'players': {'online': 1, 'max': 8}, 'description': 'открыт ' + 'x' * 300})))
                packet(s, read(s))
            except (EOFError, OSError):
                pass

java = sys.argv[2] if len(sys.argv) > 2 else sorted(glob.glob(os.path.expandvars(r'%APPDATA%\Wavelauncher\java\**\bin\java.exe'), recursive=True))[0]
free = socket.socket(); free.bind(('127.0.0.1', 0)); port = free.getsockname()[1]; free.close()
p = subprocess.Popen([java, '-jar', sys.argv[1], '--share', str(port)], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
late = threading.Timer(90, p.kill)
late.daemon = True
late.start()
try:
    host = None
    for l in p.stdout:
        l = l.decode(errors='replace').strip()
        print(l)
        m = re.search(r'[a-z0-9-]+(\.[a-z0-9-]+){2,}', l)
        if m and not l.startswith('Picked up'): host = m[0]; break
    assert host, 'no address'
    time.sleep(1)
    closed = ask(host, host)
    assert closed['version']['name'] == 'Wavelauncher' and closed['players']['max'] == 0, closed
    print('closed world:', closed['description'])
    door = socket.create_server(('127.0.0.1', port))
    threading.Thread(target=world, args=(door,), daemon=True).start()
    r = ask(host, host)
    assert r['version']['name'] == 'test' and len(r['description']) > 300, r
    print('open world: answers')
    gone = ask('no-such-world.' + host.split('.', 1)[1], host)
    assert gone['version']['name'] == 'e4mc' and gone['players']['max'] == 0, gone
    print('unknown address:', gone['description'])
finally:
    p.kill()
os._exit(0)
