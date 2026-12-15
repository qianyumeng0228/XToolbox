# -*- coding: utf-8 -*-
"""Kotlin 括号配平 + 关键 import 存在性粗检"""
import glob
import re
import os

root = r'F:\新建文件夹\X工具箱_交付\XToolbox\app\src\main\kotlin'
files = glob.glob(root + r'\**\*.kt', recursive=True)
print('Kotlin files:', len(files))

issues = []
for f in files:
    src = open(f, encoding='utf-8').read()
    s = re.sub(r'\"\"\"[\s\S]*?\"\"\"', '', src)
    s = re.sub(r'"(?:[^"\\]|\\.)*"', '', s)
    s = re.sub(r'//.*$', '', s, flags=re.M)
    for op, cl in [('{', '}'), ('(', ')'), ('[', ']')]:
        if s.count(op) != s.count(cl):
            rel = os.path.relpath(f, root)
            issues.append((rel, op, s.count(op), s.count(cl)))
print('brace issues:', issues if issues else 'NONE')

# 关键引用存在性：工程内自研类被引用处应有对应 import（简单检查类名是否至少出现过一次）
required_classes = [
    'PrivilegeRouter', 'PrivilegeLevel', 'PrivilegeStatus', 'ShellCommand', 'ShellResult',
    'ShizukuClient', 'RootClient', 'DeviceOwnerProbe', 'SelfDeviceOwnerProbe', 'DhizukuProbe',
    'NormalExecutor', 'ShizukuExecutor', 'DeviceOwnerExecutor', 'RootExecutor',
    'Executor', 'AppContainer', 'ToolRegistry', 'XToolboxApp', 'XToolboxTheme',
    'UpgradeGuideDialog', 'PermissionBadge', 'ModuleEntry',
]
all_src = ''
for f in files:
    all_src += open(f, encoding='utf-8').read()
missing = [c for c in required_classes if c not in all_src]
print('missing class refs:', missing if missing else 'NONE')
