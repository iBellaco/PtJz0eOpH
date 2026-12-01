from pathlib import Path
import unittest

import yaml


ROOT = Path(__file__).parents[1]
WORKFLOWS = ROOT / 'workflows'


def trigger(workflow):
    # PyYAML 6 still accepts YAML 1.1's boolean spelling for an unquoted `on`.
    return workflow.get('on', workflow.get(True, {}))


class WorkflowBranchOrderTest(unittest.TestCase):
    def test_fix_error_has_its_own_push_workflow(self):
        workflow = yaml.safe_load((WORKFLOWS / 'fix-error.yml').read_text())
        events = trigger(workflow)
        self.assertEqual(['fix-error'], events['push']['branches'])
        self.assertNotIn('pull_request', events)

    def test_full_validation_runs_after_fix_is_merged(self):
        workflow = yaml.safe_load((WORKFLOWS / 'build-apk.yml').read_text())
        events = trigger(workflow)
        self.assertEqual(['main', 'coach-validacion'], events['push']['branches'])
        self.assertEqual(['main'], events['pull_request']['branches'])


if __name__ == '__main__':
    unittest.main()
