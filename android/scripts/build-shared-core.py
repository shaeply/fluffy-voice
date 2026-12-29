#!/usr/bin/env python3
"""Build the shared Rust JNI adapter with the existing Rust/Android toolchains."""
import argparse
from contextlib import contextmanager
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
import time


@contextmanager
def build_lock(path):
    # Cargo protects compilation, but its lock ends before the artifact copy.
    # Keep configurations from replacing the shared output in that interval.
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('a+b') as handle:
        if os.name == 'nt':
            import msvcrt
            if handle.tell() == 0:
                handle.write(b'\0')
                handle.flush()
            handle.seek(0)
            msvcrt.locking(handle.fileno(), msvcrt.LK_LOCK, 1)
        else:
            import fcntl
            fcntl.flock(handle.fileno(), fcntl.LOCK_EX)
        try:
            yield
        finally:
            if os.name == 'nt':
                handle.seek(0)
                msvcrt.locking(handle.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                fcntl.flock(handle.fileno(), fcntl.LOCK_UN)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    clients = Path(__file__).resolve().parents[2]
    cargo = shutil.which('cargo') or str(Path(os.environ.get('CARGO_HOME', Path.home() / '.cargo')) / 'bin' / ('cargo.exe' if os.name == 'nt' else 'cargo'))
    if not Path(cargo).is_file():
        parser.error('Rust is required; configure cargo before building the shared core')
    env = os.environ.copy()
    env['GOVORUN_APP_VERSION'] = re.search(r'versionName = \"([^\"]+)\"', (clients / 'android/app/build.gradle.kts').read_text()).group(1)
    # All clients reuse one existing application cache; do not add an Android Rust cache.
    target_dir = Path(env.get('CARGO_TARGET_DIR', clients / 'shared/target')).resolve()
    env['CARGO_TARGET_DIR'] = str(target_dir)
    command = [cargo, 'build', '--locked', '--release', '--manifest-path', str(clients / 'shared/Cargo.toml'), '-p', 'govorun-jvm-bridge']
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    if not sdk:
        parser.error('Set ANDROID_HOME to the existing Android SDK')
    host_tag = {'Darwin': 'darwin-x86_64', 'Linux': 'linux-x86_64', 'Windows': 'windows-x86_64'}[platform.system()]
    is_windows = (os.name == 'nt')
    # Auto-detect any installed Android NDK in the SDK instead of hardcoding one
    # revision. Different NDK releases name the clang wrapper for different API
    # levels (android21/24/31). On Windows the bare `...-clang` file is NOT a
    # Win32 executable (os error 193); the runnable wrapper is the `.cmd`
    # shim, so try `.cmd` candidates first there.
    base_candidates = [
        'aarch64-linux-android31-clang',
        'aarch64-linux-android24-clang',
        'aarch64-linux-android21-clang',
    ]
    if is_windows:
        clang_candidates = [c + '.cmd' for c in base_candidates] + base_candidates
    else:
        clang_candidates = base_candidates
    tools = None
    linker = None
    ndk_root = Path(sdk) / 'ndk'
    if ndk_root.is_dir():
        # Prefer the highest revision number; the directory names sort by revision.
        for ndk_dir in sorted(ndk_root.iterdir(), reverse=True):
            if not ndk_dir.is_dir():
                continue
            bin_dir = ndk_dir / 'toolchains/llvm/prebuilt' / host_tag / 'bin'
            if not bin_dir.is_dir():
                continue
            for cand in clang_candidates:
                candidate = bin_dir / cand
                if candidate.is_file():
                    tools = bin_dir
                    linker = candidate
                    break
            if linker:
                break
    if not linker:
        parser.error('Install an Android NDK in the existing SDK (sdkmanager "ndk;28.2.13676358")')
    env['CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER'] = str(linker)
    env['CC_aarch64_linux_android'] = str(linker)
    env['AR_aarch64_linux_android'] = str(tools / ('llvm-ar.exe' if os.name == 'nt' else 'llvm-ar'))
    # Rust keeps source paths for panic messages; the build account's home stays out of the APK.
    env['CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS'] = ('-C link-arg=-Wl,-z,max-page-size=16384 '
                                                          f'--remap-path-prefix={Path.home()}=~')
    command.extend(['--target', 'aarch64-linux-android'])
    source = target_dir / 'aarch64-linux-android/release/libgovorun_jvm_bridge.so'
    destination = args.output / 'arm64-v8a/libgovorun_jvm_bridge.so'
    args.output.mkdir(parents=True, exist_ok=True)
    log = args.output / 'shared-core-build.log'
    started = time.monotonic()
    with build_lock(target_dir / '.govorun-jni-build.lock'):
        with log.open('w') as stream:
            result = subprocess.run(command, cwd=clients, env=env, stdout=stream, stderr=subprocess.STDOUT)
        if result.returncode:
            print(f'FAIL shared JNI build; {log}')
            print('\n'.join(log.read_text().splitlines()[-20:]))
            return result.returncode
        if not source.is_file() or source.is_symlink():
            raise RuntimeError('Shared JNI build produced no regular library')
        if str(Path.home()).encode() in source.read_bytes():
            raise RuntimeError('Shared JNI library embeds the build account home path')
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, destination)
    print(f'PASS shared JNI Android arm64: {time.monotonic() - started:.2f}s; {destination}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
