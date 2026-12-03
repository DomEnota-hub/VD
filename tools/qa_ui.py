"""Select controls from current accessibility XML, never from guessed coordinates."""
import re

def _bounds(node):
    values = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds', ''))
    if values is None:
        return False
    x1, y1, x2, y2 = map(int, values.groups())
    return x2 > x1 and y2 > y1

def _visible_nodes(tree, package):
    def walk(node, enabled=True):
        enabled = enabled and node.get('enabled', 'true') == 'true'
        if enabled and node.get('package') == package and _bounds(node):
            yield node
        for child in node:
            yield from walk(child, enabled)
    return list(walk(tree))

def _label(node, label):
    text = node.get('text', '')
    return text == label or text.startswith(label + '\n') or text.startswith(label + ', ')

def find_label(tree, package, label):
    nodes = _visible_nodes(tree, package)
    return next((node for node in nodes if _label(node, label)), None)

def password_field(tree, package, label):
    candidates = [node for node in _visible_nodes(tree, package)
                  if node.get('class') == 'android.widget.EditText'
                  and node.get('password') == 'true'
                  and any(_label(child, label) for child in node.iter('node'))]
    # Never type a PIN into a normal field or into an ambiguous target.
    return candidates[0] if len(candidates) == 1 else None


def permission_deny_button(tree):
    """Only known system permission controllers, never a same-label app button."""
    for package in ('com.android.permissioncontroller', 'com.google.android.permissioncontroller'):
        for node in _visible_nodes(tree, package):
            resource = node.get('resource-id', '')
            if resource in (package + ':id/permission_deny_button',
                            package + ':id/permission_deny_and_dont_ask_again_button'):
                return node
    return None
