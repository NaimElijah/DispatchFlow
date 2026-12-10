# Usability questionnaire, in English

The text of the English Google Form ([ADR-186]). A question changes here first, in the [Hebrew
version](../he/questionnaire.md) too, and then the forms follow. How the answers are scored is in
the [study plan's section 9](../study-plan.md#9-analysis-and-reporting).

**Sources:**
- The ten statements of part 6 are the System Usability Scale (Brooke 1996), in the revised
  wording of Bangor, Kortum and Miller (2008), with "DispatchFlow" in place of "the product".
- The rating after each task is the Single Ease Question (Sauro and Dumas 2009).

Never reorder or reword the SUS: its score depends on the odd and even items.

## The form's settings

Set as [ADR-186] decides:
- **The owner:** the facilitator's own Google account, with 2-step verification on, and no
  collaborators.
- **Identity:**
  - *Collect email addresses*: *Do not collect*.
  - *Limit to 1 response*: off.
  - *Allow response editing*: off.
  - No question that takes a file.
- **The code:** one pre-filled link for each code, P1 to P8, made with *Get pre-filled link*. The
  facilitator opens the participant's own link, so the participant never picks a code.
- **When it accepts responses:** *Accepting responses* is on only while a session runs.
- **The link:** the form's links never go into the repository or a chat.
- **Layout:** one section for each part below, in this order. Every question is required unless it
  is marked optional.

## The form's description

Please don't write your name, or anyone else's, anywhere in this form.

## Part 0: Your code

1. Your participant code. The facilitator has filled it in. *(A list: P1 to P8.)*

## Part 1: About you, before the tasks

1. Have you ever planned deliveries, shifts or schedules for other people, at work or in your
   studies? *(No / Yes, now and then / Yes, regularly)*
2. How often do you use a spreadsheet, such as Excel or Google Sheets? *(Never / A few times a
   year / Every month / Every week / Every day)*
3. Have you used a system that plans routes or dispatches deliveries before? *(No / Yes)*
4. Have you seen DispatchFlow shown before, for example at the course's hackathon? *(No / Yes)*

## Parts 2 to 5: After task 1, 2, 3 and 4

The same two questions, in one section per task, titled "After task 1" to "After task 4".

1. Overall, how difficult or easy was the task to complete? *(A scale from 1 to 7. 1: Very
   difficult. 7: Very easy.)*
2. What, if anything, made this task hard? Please write no names. *(Optional; a paragraph)*

## Part 6: DispatchFlow as a whole

For each statement, choose how much you agree, from 1 (strongly disagree) to 5 (strongly agree).
Answer every statement with your first reaction. If you can't answer one, choose 3.

*(Each statement on a scale from 1 to 5. 1: Strongly disagree. 5: Strongly agree.)*

1. I think that I would like to use DispatchFlow frequently.
2. I found DispatchFlow unnecessarily complex.
3. I thought DispatchFlow was easy to use.
4. I think that I would need the support of a technical person to be able to use DispatchFlow.
5. I found the various functions in DispatchFlow were well integrated.
6. I thought there was too much inconsistency in DispatchFlow.
7. I would imagine that most people would learn to use DispatchFlow very quickly.
8. I found DispatchFlow very awkward to use.
9. I felt very confident using DispatchFlow.
10. I needed to learn a lot of things before I could get going with DispatchFlow.

## Part 7: Last questions

1. What was the most confusing moment, and where in DispatchFlow was it? Please write no names.
   *(Optional; a paragraph)*
2. If you could change one thing in DispatchFlow, what would it be? Please write no names.
   *(Optional; a paragraph)*
3. Was there anything you expected to find and didn't? Please write no names. *(Optional; a
   paragraph)*

## References

- Bangor, A., Kortum, P. T., and Miller, J. T. (2008). An empirical evaluation of the System
  Usability Scale. *International Journal of Human–Computer Interaction*, 24(6), 574–594.
- Brooke, J. (1996). SUS: A "quick and dirty" usability scale. In *Usability Evaluation in
  Industry*. Taylor & Francis.
- Sauro, J., and Dumas, J. S. (2009). Comparison of three one-question, post-task usability
  questionnaires. *Proceedings of CHI 2009*.

[ADR-186]: ../../../ADRs/ADR-186-the-usability-questionnaire-runs-in-google-forms-and-collects-only-a-participant-code.md
