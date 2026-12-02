"""Test the actual audit functions without starting an Android device."""
import ast
import json
from pathlib import Path
import unittest
from unittest.mock import Mock
import xml.etree.ElementTree as ET

source = ast.parse(Path(__file__).with_name('audit-portuguese-device.py').read_text())
functions = ast.Module(body=[n for n in source.body if isinstance(n, ast.FunctionDef) and n.name in
    ('app_nodes', 'app_has_rendered_content', 'is_channel_name', 'is_announcement_body', 'ui_text_candidates', 'node_bounds',
     'onboarding_fallback_point', 'finish_onboarding', 'extract_kotlin_regex_pattern', 'tap', 'back', 'dismiss_theme_sheet')], type_ignores=[])
namespace = {'ET': ET, 'APP': 'com.wrcoach', 're': __import__('re'), 'json': json}
exec(compile(functions, 'audit-portuguese-device.py', 'exec'), namespace)
candidates = namespace['ui_text_candidates']


class DeviceTextAuditTest(unittest.TestCase):
    def test_pattern_loader_keeps_all_concatenated_kotlin_literals(self):
        kotlin_source = 'val pattern = Regex("actividad|" + "anuncios?", RegexOption.IGNORE_CASE)'
        self.assertEqual(
            'actividad|anuncios?',
            namespace['extract_kotlin_regex_pattern'](kotlin_source),
        )

    def test_channel_brand_is_preserved_and_its_live_label_still_checked(self):
        self.assertEqual(['Ao vivo'], candidates([
            {'resource-id': 'streamer_channel_name', 'text': 'hola'},
            {'resource-id': 'streamer_live_label', 'text': 'Ao vivo'}]))

    def test_identical_spanish_word_elsewhere_is_still_checked(self):
        self.assertEqual(['hola'], candidates([
            {'resource-id': 'com.wrcoach:id/streamer_channel_name', 'text': 'hola'},
            {'resource-id': 'other_label', 'text': 'hola'}]))

    def test_an_untagged_or_similarly_named_label_is_not_exempt(self):
        self.assertEqual(['hola', 'en vivo'], candidates([
            {'text': 'hola'}, {'resource-id': 'streamer_channel_name_other', 'text': 'en vivo'}]))

    def test_accessibility_text_is_always_checked(self):
        self.assertEqual(['en vivo'], candidates([
            {'resource-id': 'streamer_channel_name', 'text': 'hola', 'content-desc': 'en vivo'}]))

    def test_remote_announcement_body_is_authored_but_dialog_labels_are_checked(self):
        nodes = [
            {'text': 'AVISO URGENTE / MANUTENÇÃO'},
            {'text': 'Entendido'},
            {'class': 'android.widget.ScrollView', 'text': 'mensaje en español'},
            {'class': 'android.widget.TextView', 'text': 'etiqueta en español'},
        ]
        self.assertEqual(['AVISO URGENTE / MANUTENÇÃO', 'Entendido', 'etiqueta en español'], candidates(nodes))
        self.assertEqual(['mensaje en español', 'etiqueta en español'], candidates(nodes[2:]))

    def test_only_application_nodes_enter_the_audit(self):
        xml = '<hierarchy><node package="com.wrcoach" text="Início"/><node package="android" text="Español"/></hierarchy>'
        self.assertEqual(['Início'], candidates(namespace['app_nodes'](xml)))

    def test_launcher_hierarchy_is_not_treated_as_rendered_coach(self):
        xml = '<hierarchy><node package="com.google.android.apps.nexuslauncher" text="Phone"/></hierarchy>'
        self.assertFalse(namespace['app_has_rendered_content'](xml))

    def test_coach_root_without_text_waits_for_the_first_rendered_surface(self):
        empty = '<hierarchy><node package="com.wrcoach" text="" content-desc=""/></hierarchy>'
        ready = '<hierarchy><node package="com.wrcoach" text="Escolha seu idioma"/></hierarchy>'
        self.assertFalse(namespace['app_has_rendered_content'](empty))
        self.assertTrue(namespace['app_has_rendered_content'](ready))

    def test_onboarding_fallback_prefers_wide_clickable_control_at_bottom(self):
        nodes = [
            {'clickable': 'true', 'enabled': 'true', 'bounds': '[20,40][120,90]'},
            {'clickable': 'true', 'enabled': 'true', 'bounds': '[24,540][296,592]'},
            {'clickable': 'false', 'enabled': 'true', 'bounds': '[0,600][320,640]'},
        ]
        self.assertEqual((160, 566), namespace['onboarding_fallback_point'](nodes, 320, 640))

    def test_onboarding_fallback_retains_safe_coordinate_for_incomplete_tree(self):
        self.assertEqual((160, 576), namespace['onboarding_fallback_point']([], 320, 640))

    def test_information_tap_accepts_the_installed_plural_portuguese_label(self):
        state = dict(namespace)
        try:
            namespace['app_nodes'] = Mock(return_value=[
                {'content-desc': 'Informações', 'bounds': '[0,0][20,20]'},
            ])
            namespace['window'] = Mock(return_value='screen')
            namespace['node_bounds'] = Mock(return_value=(0, 0, 20, 20))
            namespace['adb'] = Mock()
            namespace['time'] = Mock()
            namespace['snapshot'] = Mock()
            namespace['tap']('Informação', attempts=1)
            namespace['adb'].assert_called_once_with('shell', 'input', 'tap', '10', '10')
        finally:
            namespace.clear()
            namespace.update(state)

    def test_theme_sheet_dismissal_uses_the_localized_accessibility_control(self):
        state = dict(namespace)
        try:
            namespace['tap'] = Mock()
            namespace['CURRENT_LANGUAGE'] = 'pt'
            namespace['dismiss_theme_sheet']()
            namespace['tap'].assert_called_once_with('Fechar', scrolling=6, scroll_direction='up')
            namespace['tap'].reset_mock()
            namespace['CURRENT_LANGUAGE'] = 'es'
            namespace['dismiss_theme_sheet']()
            namespace['tap'].assert_called_once_with('Cerrar', scrolling=6, scroll_direction='up')
        finally:
            namespace.clear()
            namespace.update(state)

    def test_theme_sheet_close_control_exposes_a_localized_accessibility_label(self):
        dialog = Path('app/src/main/java/com/example/ui/components/ThemeCustomizationDialog.kt').read_text()
        self.assertIn('val closeDescription = tr("Cerrar")', dialog)
        self.assertIn('contentDescription = closeDescription', dialog)
        self.assertIn('.testTag("theme_close_button")', dialog)

    def test_theme_sheet_has_a_dashboard_level_back_fallback(self):
        screen = Path('app/src/main/java/com/example/ui/screens/MainDraftingScreen.kt').read_text()
        fallback = screen.split('BackHandler(enabled = showThemeDialog)', 1)[1].split(
            'Box(modifier = Modifier.fillMaxSize())', 1)[0]
        self.assertIn('showThemeDialog = false', fallback)

    def test_faq_answer_returns_to_dashboard_before_switching_tabs(self):
        audit = Path(__file__).with_name('audit-portuguese-device.py').read_text()
        section = audit.split('tap("Perguntas Frequentes (FAQ)", scrolling=6)', 1)[1]
        section = section.split('for tab in ["Seleção", "Classificação", "Catálogo", "Usuário"]:', 1)[0]
        self.assertIn('tap("Entendido")', section)
        self.assertIn('tap("Voltar")', section)

    def test_last_onboarding_page_requires_dashboard_and_retries(self):
        state = dict(namespace)
        try:
            namespace['tap'] = Mock()
            namespace['window'] = Mock(return_value='screen')
            namespace['app_nodes'] = Mock(side_effect=[
                [{'text': '¡Comenzar ahora!'}] for _ in range(12)
            ] + [[{'text': '🎨'}]])
            namespace['time'] = Mock()
            namespace['finish_onboarding']('¡Comenzar ahora!')
            self.assertEqual(2, namespace['tap'].call_count)
        finally:
            namespace.clear()
            namespace.update(state)

    def test_language_selection_retries_until_portuguese_state_is_visible(self):
        state = dict(namespace)
        try:
            namespace['tap'] = Mock()
            namespace['window'] = Mock(return_value='screen')
            namespace['app_nodes'] = Mock(side_effect=[
                *([[{'text': 'Continuar en Español'}]] * 8),
                [{'text': 'Continuar em Português'}],
            ])
            namespace['time'] = Mock()
            namespace['snapshot'] = Mock()
            namespace['select_language_option'] = Mock()
            # The helper is loaded below from the source so this test also
            # protects the retry contract without booting an emulator.
            source = ast.parse(Path(__file__).with_name('audit-portuguese-device.py').read_text())
            helper = next(node for node in source.body
                          if isinstance(node, ast.FunctionDef) and node.name == 'select_language_option')
            exec(compile(ast.Module(body=[helper], type_ignores=[]),
                         'audit-portuguese-device.py', 'exec'), namespace)
            namespace['select_language_option'](('Português', 'Portugués'), 'Continuar em Português')
            self.assertEqual(2, namespace['tap'].call_count)
            namespace['snapshot'].assert_not_called()
        finally:
            namespace.clear()
            namespace.update(state)
