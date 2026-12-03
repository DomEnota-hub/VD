import sys
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from qa_ui import find_label, password_field, permission_deny_button

PKG = 'com.domenota.arcanum.debug'
def tree(body):
    return ET.fromstring('<hierarchy>' + body + '</hierarchy>')
def node(label='', package=PKG, extra='', children=''):
    return f'<node package="{package}" text="{label}" enabled="true" bounds="[1,2][101,82]" {extra}>{children}</node>'

class UiSelectionTest(unittest.TestCase):
    def test_label_ignores_other_packages(self):
        self.assertIsNone(find_label(tree(node('Продолжить', package='android')), PKG, 'Продолжить'))
    def test_disabled_parent_cannot_be_tapped(self):
        t = tree('<node enabled="false">' + node('Продолжить') + '</node>')
        self.assertIsNone(find_label(t, PKG, 'Продолжить'))
    def test_merged_label_is_supported(self):
        n = find_label(tree(node('Без защиты&#10;Описание')), PKG, 'Без защиты')
        self.assertIsNotNone(n)
    def test_empty_bounds_are_not_visible(self):
        t = tree('<node package="'+PKG+'" text="Продолжить" enabled="true" bounds="[0,0][0,0]"/>')
        self.assertIsNone(find_label(t, PKG, 'Продолжить'))
    def test_nested_label_resolves_actual_password_field(self):
        t = tree(node('', extra='class="android.widget.EditText" password="true"', children=node('Новый PIN-код')))
        self.assertEqual('android.widget.EditText', password_field(t, PKG, 'Новый PIN-код').get('class'))
    def test_merged_editable_label_is_supported(self):
        t = tree(node('Введите PIN-код', extra='class="android.widget.EditText" password="true"'))
        self.assertIsNotNone(password_field(t, PKG, 'Введите PIN-код'))
    def test_non_password_editable_is_rejected(self):
        t = tree(node('Введите PIN-код', extra='class="android.widget.EditText" password="false"'))
        self.assertIsNone(password_field(t, PKG, 'Введите PIN-код'))
    def test_ambiguous_password_fields_are_rejected(self):
        xml = node('Введите PIN-код', extra='class="android.widget.EditText" password="true"')
        self.assertIsNone(password_field(tree(xml+xml), PKG, 'Введите PIN-код'))

class PermissionButtonTest(unittest.TestCase):
    def test_known_system_deny_button_is_selected(self):
        p = 'com.android.permissioncontroller'
        t = tree(node("Don't allow", package=p, extra='resource-id="'+p+':id/permission_deny_button"'))
        self.assertIsNotNone(permission_deny_button(t))
    def test_same_resource_suffix_in_app_is_not_a_system_dialog(self):
        t = tree(node("Don't allow", extra='resource-id="'+PKG+':id/permission_deny_button"'))
        self.assertIsNone(permission_deny_button(t))
    def test_disabled_system_button_is_not_selected(self):
        p = 'com.android.permissioncontroller'
        t = tree('<node enabled="false">'+node("Don't allow", package=p,
            extra='resource-id="'+p+':id/permission_deny_button"')+'</node>')
        self.assertIsNone(permission_deny_button(t))

if __name__ == '__main__': unittest.main()
